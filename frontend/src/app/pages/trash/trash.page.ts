import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ApiService } from '../../core/api.service';
import { apiErrorMessage } from '../../core/errors';
import { NotificationService } from '../../core/notification.service';
import { TrashFile, TrashFolder, TrashResponse } from '../../core/models';
import { FileSizePipe } from '../../shared/file-size.pipe';

@Component({
  selector: 'app-trash-page',
  imports: [DatePipe, FileSizePipe],
  templateUrl: './trash.page.html',
  styleUrl: './trash.page.css'
})
export class TrashPage implements OnInit {
  readonly trash = signal<TrashResponse | null>(null);
  readonly loading = signal(true);

  private readonly api = inject(ApiService);
  private readonly notifications = inject(NotificationService);

  ngOnInit(): void {
    void this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.trash.set(await this.api.listTrash());
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  async restoreFolder(folder: TrashFolder): Promise<void> {
    try {
      await this.api.restoreFolder(folder.id);
      this.notifications.success('Folderul a fost restaurat.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async restoreFile(file: TrashFile): Promise<void> {
    try {
      await this.api.restoreFile(file.id);
      this.notifications.success('Fișierul a fost restaurat.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async purgeFolder(folder: TrashFolder): Promise<void> {
    if (!window.confirm(`Ștergi definitiv folderul „${folder.name}”?`)) {
      return;
    }
    try {
      await this.api.purgeFolder(folder.id);
      this.notifications.success('Folderul a fost șters definitiv.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async purgeFile(file: TrashFile): Promise<void> {
    if (!window.confirm(`Ștergi definitiv fișierul „${file.name}”?`)) {
      return;
    }
    try {
      await this.api.purgeFile(file.id);
      this.notifications.success('Fișierul a fost șters definitiv.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }
}
