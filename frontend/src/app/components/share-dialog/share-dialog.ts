import { DatePipe } from '@angular/common';
import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../../core/api.service';
import { apiErrorMessage } from '../../core/errors';
import { ShareInfo } from '../../core/models';
import { NotificationService } from '../../core/notification.service';

@Component({
  selector: 'app-share-dialog',
  imports: [FormsModule, DatePipe],
  templateUrl: './share-dialog.html',
  styleUrl: './share-dialog.css'
})
export class ShareDialog {
  readonly resourceId = input.required<string>();
  readonly resourceType = input.required<'FILE' | 'FOLDER'>();
  readonly name = input.required<string>();
  readonly closed = output<void>();

  permission: 'VIEW' | 'EDIT' = 'VIEW';
  hours = 168;
  readonly loading = signal(false);
  readonly error = signal('');
  readonly created = signal<ShareInfo | null>(null);

  private readonly api = inject(ApiService);
  private readonly notifications = inject(NotificationService);

  async create(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const share = await this.api.createShare(
        this.resourceId(),
        this.resourceType(),
        this.permission,
        this.hours
      );
      this.created.set(share);
      this.notifications.success('Linkul de partajare a fost creat.');
    } catch (error) {
      this.error.set(apiErrorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  async copy(): Promise<void> {
    const share = this.created();
    if (!share) {
      return;
    }
    try {
      await navigator.clipboard.writeText(share.url);
      this.notifications.success('Linkul a fost copiat.');
    } catch {
      this.notifications.error('Linkul nu a putut fi copiat.');
    }
  }
}
