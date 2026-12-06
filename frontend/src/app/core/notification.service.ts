import { Injectable, signal } from '@angular/core';

export interface Notice {
  text: string;
  type: 'success' | 'error';
}

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly messageState = signal<Notice | null>(null);
  private timer: ReturnType<typeof setTimeout> | null = null;

  readonly message = this.messageState.asReadonly();

  success(text: string): void {
    this.show(text, 'success');
  }

  error(text: string): void {
    this.show(text, 'error');
  }

  show(text: string, type: 'success' | 'error'): void {
    this.messageState.set({ text, type });
    if (this.timer) {
      clearTimeout(this.timer);
    }
    this.timer = setTimeout(() => this.messageState.set(null), 4000);
  }
}
