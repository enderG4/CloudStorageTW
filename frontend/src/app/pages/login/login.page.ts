import { Component, inject, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { apiErrorMessage } from '../../core/errors';
import { NotificationService } from '../../core/notification.service';

@Component({
  selector: 'app-login-page',
  imports: [FormsModule],
  templateUrl: './login.page.html',
  styleUrl: './login.page.css'
})
export class LoginPage implements OnInit {
  mode: 'login' | 'register' = 'login';
  email = '';
  password = '';
  displayName = '';
  username = '';
  loading = false;
  error = '';

  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly notifications = inject(NotificationService);
  private returnUrl = '/drive';

  ngOnInit(): void {
    this.returnUrl = this.route.snapshot.queryParamMap.get('returnUrl') ?? '/drive';
    if (this.auth.isAuthenticated()) {
      void this.router.navigateByUrl(this.returnUrl);
    }
  }

  setMode(mode: 'login' | 'register'): void {
    this.mode = mode;
    this.error = '';
  }

  async submit(): Promise<void> {
    if (this.loading) {
      return;
    }
    this.error = '';

    if (this.mode === 'register') {
      if (!this.displayName.trim() || !this.username.trim()) {
        this.error = 'Completează numele și username-ul.';
        return;
      }
      if (this.password.length < 8) {
        this.error = 'Parola trebuie să aibă cel puțin 8 caractere.';
        return;
      }
    }

    this.loading = true;
    try {
      if (this.mode === 'register') {
        await this.auth.register({
          email: this.email,
          username: this.username,
          displayName: this.displayName,
          password: this.password
        });
        this.notifications.success('Contul a fost creat.');
      } else {
        await this.auth.login(this.email, this.password);
        this.notifications.success('Bine ai revenit!');
      }
      await this.router.navigateByUrl(this.returnUrl);
    } catch (error) {
      this.error = apiErrorMessage(error);
    } finally {
      this.loading = false;
    }
  }
}
