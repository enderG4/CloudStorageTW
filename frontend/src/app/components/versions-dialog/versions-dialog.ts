import { DatePipe } from '@angular/common';
import { Component, inject, input, OnInit, output, signal } from '@angular/core';
import { ApiService } from '../../core/api.service';
import { apiErrorMessage } from '../../core/errors';
import { FileItem, VersionInfo } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { FileSizePipe } from '../../shared/file-size.pipe';
import { saveBlob } from '../../shared/download';

@Component({
  selector: 'app-versions-dialog',
  imports: [DatePipe, FileSizePipe],
  templateUrl: './versions-dialog.html',
  styleUrl: './versions-dialog.css'
})
export class VersionsDialog implements OnInit {
  readonly file = input.required<FileItem>();
  readonly closed = output<void>();
  readonly changed = output<void>();

  readonly versions = signal<VersionInfo[]>([]);
  readonly loading = signal(true);
  readonly error = signal('');

  private readonly api = inject(ApiService);
  private readonly notifications = inject(NotificationService);

  ngOnInit(): void {
    void this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.versions.set(await this.api.listVersions(this.file().id));
    } catch (error) {
      this.error.set(apiErrorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  async download(version: VersionInfo): Promise<void> {
    try {
      const blob = await this.api.downloadFile(this.file().id, version.versionNumber);
      saveBlob(blob, `${this.file().name}.v${version.versionNumber}`);
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async restore(version: VersionInfo): Promise<void> {
    if (!window.confirm(`Restaurezi versiunea ${version.versionNumber}?`)) {
      return;
    }
    try {
      await this.api.restoreVersion(this.file().id, version.versionNumber);
      this.notifications.success('Versiunea a fost restaurată.');
      this.changed.emit();
      this.closed.emit();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }
}
