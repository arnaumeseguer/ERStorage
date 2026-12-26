export interface UserResponse {
  id: string;
  email: string;
  displayName: string;
  storageUsedBytes: number;
  storageQuotaBytes: number;
  guest: boolean;
  expiresAt: string | null;
}

export interface LoginResponse {
  accessToken: string;
  expiresInSeconds: number;
  user: UserResponse;
}

export interface FolderResponse {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
  updatedAt: string;
  deletedAt: string | null;
}

export interface BreadcrumbItem {
  id: string;
  name: string;
}

export type PreviewType = 'IMAGE' | 'PDF' | 'TEXT';

export interface FileResponse {
  id: string;
  name: string;
  folderId: string | null;
  contentType: string;
  sizeBytes: number;
  previewType: PreviewType | null;
  thumbnailUrl: string | null;
  createdAt: string;
  updatedAt: string;
  deletedAt: string | null;
}

export interface FolderContentsResponse {
  folder: FolderResponse | null;
  breadcrumbs: BreadcrumbItem[];
  folders: FolderResponse[];
  files: FileResponse[];
}

export interface TrashResponse {
  folders: FolderResponse[];
  files: FileResponse[];
  /** Each item is deleted for good this many days after its deletedAt. */
  retentionDays: number;
}

export interface DownloadUrlResponse {
  url: string;
  expiresInSeconds: number;
}

export interface PreviewUrlResponse {
  url: string;
  type: PreviewType;
  expiresInSeconds: number;
}

export interface ProblemDetail {
  title?: string;
  status: number;
  detail?: string;
  errors?: Record<string, string>;
}

export type BrowserItem =
  | { kind: 'folder'; item: FolderResponse }
  | { kind: 'file'; item: FileResponse };