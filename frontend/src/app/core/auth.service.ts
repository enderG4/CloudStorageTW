import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthResponse, User } from './models';
import { SessionService } from './session.service';

export interface RegisterPayload {
  email: string;
  username: string;
  displayName: string;
  password: string;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);
  private readonly busy = signal(false);

  readonly loading = this.busy.asReadonly();
  readonly isAuthenticated = this.session.isAuthenticated;
  readonly user = this.session.user;

  async login(email: string, password: string): Promise<User> {
    this.busy.set(true);
    try {
      const response = await firstValueFrom(
        this.http.post<AuthResponse>('/api/auth/login', { email, password })
      );
      this.session.setSession(response.accessToken, response.user);
      return response.user;
    } finally {
      this.busy.set(false);
    }
  }

  async register(payload: RegisterPayload): Promise<User> {
    this.busy.set(true);
    try {
      await firstValueFrom(this.http.post('/api/auth/register', payload));
    } finally {
      this.busy.set(false);
    }
    return this.login(payload.email, payload.password);
  }

  logout(): void {
    this.session.clear();
    void this.router.navigate(['/login']);
  }
}
