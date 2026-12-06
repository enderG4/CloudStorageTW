import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import {
  FileItem,
  FolderItem,
  FolderListing,
  FolderPathEntry,
  ResolvedShare,
  ShareInfo,
  TrashResponse,
  VersionInfo
} from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api';

  listFolders(parentId: string | null, shareToken?: string): Promise<FolderListing> {
    let params = new HttpParams();
    if (parentId) {
      params = params.set('parentId', parentId);
    }
    return firstValueFrom(
      this.http.get<FolderListing>(`${this.base}/folders`, {
        params,
        headers: this.headers(shareToken)
      })
    );
  }

  folderPath(folderId: string, shareToken?: string): Promise<FolderPathEntry[]> {
    return firstValueFrom(
      this.http.get<FolderPathEntry[]>(`${this.base}/folders/${folderId}/path`, {
        headers: this.headers(shareToken)
      })
    );
  }

  createFolder(name: string, parentId: string | null, shareToken?: string): Promise<FolderItem> {
    return firstValueFrom(
      this.http.post<FolderItem>(
        `${this.base}/folders`,
        { name, parentId },
        { headers: this.headers(shareToken) }
      )
    );
  }

  renameFolder(folderId: string, name: string, shareToken?: string): Promise<FolderItem> {
    return firstValueFrom(
      this.http.patch<FolderItem>(
        `${this.base}/folders/${folderId}`,
        { name },
        { headers: this.headers(shareToken) }
      )
    );
  }

  deleteFolder(folderId: string, shareToken?: string): Promise<void> {
    return firstValueFrom(
      this.http.delete<void>(`${this.base}/folders/${folderId}`, {
        headers: this.headers(shareToken)
      })
    );
  }

  restoreFolder(folderId: string): Promise<FolderItem> {
    return firstValueFrom(
      this.http.post<FolderItem>(`${this.base}/folders/${folderId}/restore`, {})
    );
  }

  purgeFolder(folderId: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.base}/folders/${folderId}/purge`));
  }

  getFile(fileId: string, shareToken?: string): Promise<FileItem> {
    return firstValueFrom(
      this.http.get<FileItem>(`${this.base}/files/${fileId}`, {
        headers: this.headers(shareToken)
      })
    );
  }

  uploadFile(
    file: File,
    folderId: string | null,
    name: string,
    shareToken?: string
  ): Promise<FileItem> {
    const body = new FormData();
    body.append('file', file);
    body.append('name', name);
    if (folderId) {
      body.append('folderId', folderId);
    }
    return firstValueFrom(
      this.http.post<FileItem>(`${this.base}/files`, body, {
        headers: this.headers(shareToken)
      })
    );
  }

  renameFile(fileId: string, name: string, shareToken?: string): Promise<FileItem> {
    return firstValueFrom(
      this.http.patch<FileItem>(
        `${this.base}/files/${fileId}`,
        { name },
        { headers: this.headers(shareToken) }
      )
    );
  }

  deleteFile(fileId: string, shareToken?: string): Promise<void> {
    return firstValueFrom(
      this.http.delete<void>(`${this.base}/files/${fileId}`, {
        headers: this.headers(shareToken)
      })
    );
  }

  restoreFile(fileId: string): Promise<FileItem> {
    return firstValueFrom(this.http.post<FileItem>(`${this.base}/files/${fileId}/restore`, {}));
  }

  purgeFile(fileId: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.base}/files/${fileId}/purge`));
  }

  downloadFile(fileId: string, version?: number, shareToken?: string): Promise<Blob> {
    let params = new HttpParams();
    if (version !== undefined) {
      params = params.set('version', version);
    }
    return firstValueFrom(
      this.http.get(`${this.base}/files/${fileId}/download`, {
        params,
        headers: this.headers(shareToken),
        responseType: 'blob'
      })
    );
  }

  listVersions(fileId: string, shareToken?: string): Promise<VersionInfo[]> {
    return firstValueFrom(
      this.http.get<VersionInfo[]>(`${this.base}/files/${fileId}/versions`, {
        headers: this.headers(shareToken)
      })
    );
  }

  uploadVersion(fileId: string, file: File, shareToken?: string): Promise<FileItem> {
    const body = new FormData();
    body.append('file', file);
    return firstValueFrom(
      this.http.post<FileItem>(`${this.base}/files/${fileId}/versions`, body, {
        headers: this.headers(shareToken)
      })
    );
  }

  restoreVersion(fileId: string, versionNumber: number, shareToken?: string): Promise<FileItem> {
    return firstValueFrom(
      this.http.post<FileItem>(
        `${this.base}/files/${fileId}/versions/${versionNumber}/restore`,
        {},
        { headers: this.headers(shareToken) }
      )
    );
  }

  listTrash(): Promise<TrashResponse> {
    return firstValueFrom(this.http.get<TrashResponse>(`${this.base}/trash`));
  }

  listShares(): Promise<ShareInfo[]> {
    return firstValueFrom(this.http.get<ShareInfo[]>(`${this.base}/shares`));
  }

  createShare(
    resourceId: string,
    resourceType: 'FILE' | 'FOLDER',
    permission: 'VIEW' | 'EDIT',
    expiresInHours: number
  ): Promise<ShareInfo> {
    return firstValueFrom(
      this.http.post<ShareInfo>(`${this.base}/shares`, {
        resourceId,
        resourceType,
        permission,
        expiresInHours
      })
    );
  }

  revokeShare(shareId: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.base}/shares/${shareId}`));
  }

  resolveShare(token: string): Promise<ResolvedShare> {
    return firstValueFrom(
      this.http.get<ResolvedShare>(`${this.base}/shares/resolve/${encodeURIComponent(token)}`)
    );
  }

  private headers(shareToken?: string): HttpHeaders {
    let headers = new HttpHeaders();
    if (shareToken) {
      headers = headers.set('X-Share-Token', shareToken);
    }
    return headers;
  }
}
