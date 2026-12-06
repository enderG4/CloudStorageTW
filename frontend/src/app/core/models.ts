export interface User {
  id: string;
  email: string;
  username: string;
  displayName: string;
  role: string;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: User;
}

export interface FolderItem {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface FileItem {
  id: string;
  name: string;
  folderId: string | null;
  contentType: string;
  size: number;
  checksum: string;
  currentVersion: number;
  createdAt: string;
  updatedAt: string;
}

export interface FolderListing {
  folderId: string | null;
  folderName: string;
  folders: FolderItem[];
  files: FileItem[];
}

export interface FolderPathEntry {
  id: string;
  name: string;
}

export interface VersionInfo {
  versionNumber: number;
  contentType: string;
  size: number;
  checksum: string;
  createdAt: string;
  current: boolean;
}

export interface ShareInfo {
  id: string;
  url: string;
  token: string;
  resourceId: string;
  resourceType: 'FILE' | 'FOLDER';
  permission: 'VIEW' | 'EDIT';
  createdAt: string;
  expiresAt: string;
}

export interface ResolvedShare {
  resourceId: string;
  resourceType: 'FILE' | 'FOLDER';
  permission: 'VIEW' | 'EDIT';
  ownerId: string;
  expiresAt: string;
}

export interface TrashFolder {
  id: string;
  name: string;
  parentId: string | null;
  deletedAt: string;
}

export interface TrashFile {
  id: string;
  name: string;
  folderId: string | null;
  size: number;
  deletedAt: string;
}

export interface TrashResponse {
  folders: TrashFolder[];
  files: TrashFile[];
}
