import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { apiErrorMessage } from '../../core/errors';
import { FileItem, FolderItem, FolderListing, FolderPathEntry } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { FileSizePipe } from '../../shared/file-size.pipe';
import { saveBlob } from '../../shared/download';
import { ShareDialog } from '../../components/share-dialog/share-dialog';
import { VersionsDialog } from '../../components/versions-dialog/versions-dialog';

interface ShareTarget {
  id: string;
  type: 'FILE' | 'FOLDER';
  name: string;
}

@Component({
  selector: 'app-drive-page',
  imports: [DatePipe, FileSizePipe, ShareDialog, VersionsDialog],
  templateUrl: './drive.page.html',
  styleUrl: './drive.page.css'
})
export class DrivePage {
  readonly listing = signal<FolderListing | null>(null);
  readonly path = signal<FolderPathEntry[]>([]);
  readonly folderId = signal<string | null>(null);
  readonly loading = signal(true);
  readonly uploading = signal(false);
  readonly shareTarget = signal<ShareTarget | null>(null);
  readonly versionsTarget = signal<FileItem | null>(null);

  private readonly api = inject(ApiService);
  private readonly notifications = inject(NotificationService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  constructor() {
    this.route.queryParamMap
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((params) => {
        this.folderId.set(params.get('folder'));
        void this.load();
      });
  }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      const folderId = this.folderId();
      const listing = await this.api.listFolders(folderId);
      this.listing.set(listing);
      this.path.set(folderId ? await this.api.folderPath(folderId) : []);
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  reload(): void {
    void this.load();
  }

  openFolder(folderId: string): void {
    void this.router.navigate(['/drive'], { queryParams: { folder: folderId } });
  }

  goRoot(): void {
    void this.router.navigate(['/drive']);
  }

  goPath(entry: FolderPathEntry): void {
    this.openFolder(entry.id);
  }

  async createFolder(): Promise<void> {
    const name = window.prompt('Numele folderului:');
    if (!name?.trim()) {
      return;
    }
    try {
      await this.api.createFolder(name.trim(), this.folderId());
      this.notifications.success('Folder creat.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async onFileSelected(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) {
      return;
    }
    this.uploading.set(true);
    try {
      await this.api.uploadFile(file, this.folderId(), file.name);
      this.notifications.success(`Fișierul ${file.name} a fost încărcat.`);
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    } finally {
      input.value = '';
      this.uploading.set(false);
    }
  }

  async download(file: FileItem): Promise<void> {
    try {
      const blob = await this.api.downloadFile(file.id);
      saveBlob(blob, file.name);
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async renameFolder(folder: FolderItem): Promise<void> {
    const name = window.prompt('Nume nou:', folder.name);
    if (!name?.trim() || name === folder.name) {
      return;
    }
    try {
      await this.api.renameFolder(folder.id, name.trim());
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async removeFolder(folder: FolderItem): Promise<void> {
    if (!window.confirm(`Muți folderul „${folder.name}” în coș?`)) {
      return;
    }
    try {
      await this.api.deleteFolder(folder.id);
      this.notifications.success('Folderul a fost mutat în coș.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async renameFile(file: FileItem): Promise<void> {
    const name = window.prompt('Nume nou:', file.name);
    if (!name?.trim() || name === file.name) {
      return;
    }
    try {
      await this.api.renameFile(file.id, name.trim());
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async removeFile(file: FileItem): Promise<void> {
    if (!window.confirm(`Muți fișierul „${file.name}” în coș?`)) {
      return;
    }
    try {
      await this.api.deleteFile(file.id);
      this.notifications.success('Fișierul a fost mutat în coș.');
      await this.load();
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  shareFile(file: FileItem): void {
    this.shareTarget.set({ id: file.id, type: 'FILE', name: file.name });
  }

  shareFolder(folder: FolderItem): void {
    this.shareTarget.set({ id: folder.id, type: 'FOLDER', name: folder.name });
  }

  openVersions(file: FileItem): void {
    this.versionsTarget.set(file);
  }

  typeLabel(file: FileItem): string {
    const extension = file.name.includes('.')
      ? file.name.split('.').pop() ?? ''
      : file.contentType.split('/').pop() ?? 'FILE';
    return extension.toUpperCase().slice(0, 4) || 'FILE';
  }
}
