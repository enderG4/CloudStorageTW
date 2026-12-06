import { DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { apiErrorMessage } from '../../core/errors';
import {
  FileItem,
  FolderListing,
  FolderPathEntry,
  ResolvedShare
} from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { FileSizePipe } from '../../shared/file-size.pipe';
import { saveBlob } from '../../shared/download';

@Component({
  selector: 'app-shared-page',
  imports: [DatePipe, FileSizePipe],
  templateUrl: './shared.page.html',
  styleUrl: './shared.page.css'
})
export class SharedPage implements OnInit {
  readonly resolved = signal<ResolvedShare | null>(null);
  readonly file = signal<FileItem | null>(null);
  readonly listing = signal<FolderListing | null>(null);
  readonly path = signal<FolderPathEntry[]>([]);
  readonly loading = signal(true);
  readonly error = signal('');

  private readonly api = inject(ApiService);
  private readonly notifications = inject(NotificationService);
  private readonly token = inject(ActivatedRoute).snapshot.paramMap.get('token') ?? '';

  ngOnInit(): void {
    void this.open();
  }

  async open(): Promise<void> {
    this.loading.set(true);
    try {
      const resolved = await this.api.resolveShare(this.token);
      this.resolved.set(resolved);
      if (resolved.resourceType === 'FILE') {
        this.file.set(await this.api.getFile(resolved.resourceId, this.token));
      } else {
        await this.loadFolder(resolved.resourceId);
      }
    } catch (error) {
      this.error.set(apiErrorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  async loadFolder(folderId: string): Promise<void> {
    const listing = await this.api.listFolders(folderId, this.token);
    this.listing.set(listing);
    this.path.set(await this.api.folderPath(folderId, this.token));
  }

  async openFolder(folderId: string): Promise<void> {
    try {
      await this.loadFolder(folderId);
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }

  async goRoot(): Promise<void> {
    const resolved = this.resolved();
    if (resolved?.resourceType === 'FOLDER') {
      await this.openFolder(resolved.resourceId);
    }
  }

  async download(file: FileItem): Promise<void> {
    try {
      saveBlob(await this.api.downloadFile(file.id, undefined, this.token), file.name);
    } catch (error) {
      this.notifications.error(apiErrorMessage(error));
    }
  }
}
