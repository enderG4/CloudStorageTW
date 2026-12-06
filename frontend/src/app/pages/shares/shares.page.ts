import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ApiService } from '../../core/api.service';
import { apiErrorMessage } from '../../core/errors';
import { ShareInfo } from '../../core/models';
import { NotificationService } from '../../core/notification.service';

@Component({
  selector: 'app-shares-page',
  imports: [DatePipe],
  templateUrl: './shares.page.html',
  styleUrl: './shares.page.css'
})
export class SharesPage implements OnInit {
  readonly shares = signal<ShareInfo[]>([]);
  readonly loading = signal(true);

  private readonly api = inject(ApiService);
  private readonly notifications = inject(NotificationService);

  ngOnInit(): void {
    void this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.shares.set(await this.api.listShares());
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  async copy(share: ShareInfo): Promise<void> {
    try {
      await navigator.clipboard.writeText(share.url);
      this.notifications.success('Linkul a fost copiat.');
    } catch {
      this.notifications.error('Linkul nu a putut fi copiat.');
    }
  }

  async revoke(share: ShareInfo): Promise<void> {
    if (!window.confirm('Revoci acest link de partajare?')) {
      return;
    }
    try {
      await this.api.revokeShare(share.id);
      this.notifications.success('Linkul a fost revocat.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }
}
