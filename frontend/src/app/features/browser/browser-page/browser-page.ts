import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { DatePipe } from '@angular/common';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import {
  LucideArrowDown,
  LucideArrowUp,
  LucideDownload,
  LucideDynamicIcon,
  LucideEye,
  LucideFolder,
  LucideFolderInput,
  LucideFolderOpen,
  LucideFolderPlus,
  LucideLayoutGrid,
  LucideList,
  LucidePencil,
  LucideSearchX,
  LucideTrash2,
  LucideTriangleAlert,
  LucideUpload,
  LucideX,
} from '@lucide/angular';
import { AuthService } from '../../../core/auth.service';
import { breadcrumbTrail } from '../../../core/breadcrumbs';
import { FilesApiService } from '../../../core/files-api.service';
import { httpStatus, problemMessage } from '../../../core/http-errors';
import { BrowserItem, FileResponse } from '../../../core/models';
import { ConfirmDialog } from '../../../shared/confirm-dialog/confirm-dialog';
import { ContextMenu, ContextMenuItem } from '../../../shared/context-menu/context-menu';
import { fileIcon } from '../../../shared/file-icon';
import { FileSizePipe } from '../../../shared/file-size-pipe';
import { NameDialog } from '../../../shared/name-dialog/name-dialog';
import { SortKey, sortItems } from '../../../shared/sorting';
import { MoveDialog } from '../move-dialog/move-dialog';
import { PreviewDialog } from '../preview-dialog/preview-dialog';
import { Sidebar } from '../sidebar/sidebar';
import { UploadDialog } from '../upload-dialog/upload-dialog';

type DialogState =
  | { type: 'create-folder' }
  | { type: 'upload' }
  | { type: 'preview'; fileId: string }
  | { type: 'rename' | 'move' | 'delete'; target: BrowserItem };

function targetOf(state: DialogState | null, type: 'rename' | 'move' | 'delete'): BrowserItem | null {
  if (!state || state.type !== type || !('target' in state)) {
    return null;
  }
  return state.target;
}

type ViewMode = 'list' | 'grid';

const VIEW_MODE_KEY = 'erstorage.view';

/** The list or grid choice is remembered in this browser. Storage can be blocked, so errors are ignored. */
function savedViewMode(): ViewMode {
  try {
    return localStorage.getItem(VIEW_MODE_KEY) === 'grid' ? 'grid' : 'list';
  } catch {
    return 'list';
  }
}

/** Marks a drag that started inside ERStorage, so it is never confused with files from the computer. */
const ITEM_DRAG_TYPE = 'application/x-erstorage-item';

/** The id used for "My files" (the root folder) as a drop target. */
const ROOT = 'root';

interface OpenMenu {
  x: number;
  y: number;
  label: string;
  items: ContextMenuItem[];
}

function hasFiles(event: DragEvent): boolean {
  return event.dataTransfer?.types.includes('Files') ?? false;
}

/**
 * Where the menu opens: at the pointer, or under the element when it was opened from the keyboard
 * (the menu key or Shift+F10), which gives no pointer position.
 */
function menuPosition(event: MouseEvent): { x: number; y: number } {
  if (event.clientX === 0 && event.clientY === 0) {
    const box = (event.target as HTMLElement).getBoundingClientRect();
    return { x: box.left + 16, y: box.bottom };
  }
  return { x: event.clientX, y: event.clientY };
}

@Component({
  selector: 'app-browser-page',
  imports: [
    RouterLink,
    DatePipe,
    FileSizePipe,
    Sidebar,
    NameDialog,
    ConfirmDialog,
    ContextMenu,
    MoveDialog,
    PreviewDialog,
    UploadDialog,
    LucideDynamicIcon,
    LucideDownload,
    LucideFolder,
    LucideFolderInput,
    LucideFolderOpen,
    LucideFolderPlus,
    LucideLayoutGrid,
    LucideList,
    LucidePencil,
    LucideSearchX,
    LucideTrash2,
    LucideTriangleAlert,
    LucideUpload,
    LucideX,
  ],
  templateUrl: './browser-page.html',
  styleUrl: './browser-page.scss',
})
export class BrowserPage {
  private readonly api = inject(FilesApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  readonly folderId = input<string>();

  protected readonly contents = rxResource({
    params: () => ({ folderId: this.folderId() ?? null }),
    stream: ({ params }) => this.api.getContents(params.folderId),
  });

  protected readonly sortKey = signal<SortKey>('name');
  protected readonly sortAscending = signal(true);
  protected readonly sortIcon = computed(() =>
    this.sortAscending() ? LucideArrowUp : LucideArrowDown,
  );

  protected readonly fileIcon = fileIcon;

  protected readonly trail = computed(() =>
    this.contents.hasValue() ? breadcrumbTrail(this.contents.value()) : [],
  );

  protected readonly title = computed(() => this.trail().at(-1)?.name ?? 'My files');

  private readonly pageTitle = inject(Title);

  constructor() {
    effect(() => this.pageTitle.setTitle(`${this.title()} · ERStorage`));
  }

  protected readonly folders = computed(() => {
    const list = this.contents.hasValue() ? this.contents.value().folders : [];
    const key = this.sortKey() === 'size' ? 'name' : this.sortKey();
    return sortItems(list, key, this.sortAscending());
  });

  protected readonly files = computed(() => {
    const list = this.contents.hasValue() ? this.contents.value().files : [];
    return sortItems(list, this.sortKey(), this.sortAscending());
  });

  /** Files that can be opened in the preview, in the order they are shown. */
  protected readonly previewableFiles = computed(() =>
    this.files().filter((file) => file.previewType !== null),
  );

  protected readonly viewMode = signal<ViewMode>(savedViewMode());

  /** Thumbnail links that failed (for example, they expired): those files show their icon instead. */
  protected readonly brokenThumbnails = signal<ReadonlySet<string>>(new Set());

  protected readonly isEmpty = computed(
    () => this.folders().length === 0 && this.files().length === 0,
  );

  protected readonly isNotFound = computed(() => httpStatus(this.contents.error()) === 404);

  protected readonly dialog = signal<DialogState | null>(null);
  protected readonly busy = signal(false);
  protected readonly dialogError = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly downloadingId = signal<string | null>(null);
  protected readonly draggingFiles = signal(false);
  /** The file or folder being dragged to move it, and the folder it is over. */
  protected readonly draggedItem = signal<BrowserItem | null>(null);
  protected readonly dropTarget = signal<string | null>(null);
  protected readonly droppedFiles = signal<File[]>([]);
  private dragDepth = 0;

  protected readonly isCreatingFolder = computed(() => this.dialog()?.type === 'create-folder');
  protected readonly isUploadOpen = computed(() => this.dialog()?.type === 'upload');
  protected readonly renameTarget = computed(() => targetOf(this.dialog(), 'rename'));
  protected readonly moveTarget = computed(() => targetOf(this.dialog(), 'move'));
  protected readonly deleteTarget = computed(() => targetOf(this.dialog(), 'delete'));
  protected readonly previewId = computed(() => {
    const state = this.dialog();
    return state?.type === 'preview' ? state.fileId : null;
  });

  protected setViewMode(mode: ViewMode): void {
    this.viewMode.set(mode);
    try {
      localStorage.setItem(VIEW_MODE_KEY, mode);
    } catch {
      // Not saved: it only lasts until the page is reloaded.
    }
  }

  protected showsThumbnail(file: FileResponse): boolean {
    return file.thumbnailUrl !== null && !this.brokenThumbnails().has(file.thumbnailUrl);
  }

  protected onThumbnailError(file: FileResponse): void {
    if (file.thumbnailUrl) {
      this.brokenThumbnails.update((broken) => new Set(broken).add(file.thumbnailUrl!));
    }
  }

  /** Clicking a file shows it if the browser can, and downloads it otherwise. */
  protected openFile(file: FileResponse): void {
    if (file.previewType) {
      this.openDialog({ type: 'preview', fileId: file.id });
    } else {
      this.download(file);
    }
  }

  protected sortBy(key: SortKey): void {
    if (this.sortKey() === key) {
      this.sortAscending.update((ascending) => !ascending);
    } else {
      this.sortKey.set(key);
      this.sortAscending.set(true);
    }
  }

  protected openDialog(state: DialogState): void {
    this.menu.set(null);
    this.dialogError.set(null);
    this.dialog.set(state);
  }

  protected closeDialog(): void {
    if (this.busy()) {
      return;
    }
    this.dialog.set(null);
    this.dialogError.set(null);
    this.droppedFiles.set([]);
  }

  protected createFolder(name: string): void {
    this.run(this.api.createFolder(name, this.folderId() ?? null));
  }

  protected rename(target: BrowserItem, name: string): void {
    this.run(this.api.rename(target, name));
  }

  protected move(target: BrowserItem, destinationId: string | null): void {
    this.run(this.api.move(target, destinationId));
  }

  protected remove(target: BrowserItem): void {
    this.run(this.api.remove(target), true);
  }

  protected deleteMessage(target: BrowserItem): string {
    const what =
      target.kind === 'folder'
        ? `“${target.item.name}” and everything inside it`
        : `“${target.item.name}”`;
    return `${what} will go to the trash. You can restore it from there for 30 days.`;
  }

  protected download(file: FileResponse): void {
    if (this.downloadingId()) {
      return;
    }
    this.downloadingId.set(file.id);
    this.actionError.set(null);

    this.api.getDownloadUrl(file.id).subscribe({
      next: ({ url }) => {
        this.downloadingId.set(null);
        window.location.assign(url);
      },
      error: (error) => {
        this.downloadingId.set(null);
        this.actionError.set(problemMessage(error));
      },
    });
  }

  protected onUploaded(): void {
    this.contents.reload();
    this.auth.loadCurrentUser().subscribe();
  }

  protected openUpload(files: File[] = []): void {
    this.droppedFiles.set(files);
    this.openDialog({ type: 'upload' });
  }

  protected onDragEnter(event: DragEvent): void {
    if (!hasFiles(event)) {
      return;
    }
    event.preventDefault();
    this.dragDepth++;
    this.draggingFiles.set(this.canDropHere());
  }

  protected onDragOver(event: DragEvent): void {
    // Moving something: a folder that accepts it has already called preventDefault on the way up.
    // If none did, the pointer is over something else, so no folder is lit up.
    if (this.draggedItem()) {
      if (!event.defaultPrevented) {
        this.dropTarget.set(null);
      }
      return;
    }
    if (!hasFiles(event)) {
      return;
    }
    event.preventDefault();
    if (event.dataTransfer) {
      event.dataTransfer.dropEffect = this.canDropHere() ? 'copy' : 'none';
    }
  }

  protected onDragLeave(event: DragEvent): void {
    if (!hasFiles(event)) {
      return;
    }
    this.dragDepth = Math.max(0, this.dragDepth - 1);
    if (this.dragDepth === 0) {
      this.draggingFiles.set(false);
    }
  }

  protected onDrop(event: DragEvent): void {
    if (!hasFiles(event)) {
      return;
    }
    event.preventDefault();
    this.dragDepth = 0;
    this.draggingFiles.set(false);

    const files = Array.from(event.dataTransfer?.files ?? []);
    if (files.length > 0 && this.canDropHere()) {
      this.openUpload(files);
    }
  }

  // ---------- right-click menu ----------

  protected readonly menu = signal<OpenMenu | null>(null);
  private menuOpener: HTMLElement | null = null;

  protected onItemContextMenu(event: MouseEvent, target: BrowserItem): void {
    event.preventDefault();
    // Stops here, so the menu of the empty area doesn't open too.
    event.stopPropagation();
    this.rememberOpener(event);
    const { x, y } = menuPosition(event);
    this.menu.set({ x, y, label: `Actions for ${target.item.name}`, items: this.itemActions(target) });
  }

  /** Gives the focus back to the row or card the menu was opened from, for keyboard users. */
  protected closeMenu(): void {
    this.menu.set(null);
    const opener = this.menuOpener;
    this.menuOpener = null;
    // Waits until the menu is gone. If an action opened a dialog, the dialog keeps the focus.
    setTimeout(() => {
      if (opener?.isConnected && document.activeElement === document.body) {
        opener.focus({ preventScroll: true });
      }
    });
  }

  private rememberOpener(event: MouseEvent): void {
    this.menuOpener = (event.target as HTMLElement).closest<HTMLElement>('a, button');
  }

  /** Right click on the empty part of the page: the actions of the folder itself. */
  protected onBackgroundContextMenu(event: MouseEvent): void {
    if (!this.contents.hasValue() || this.dialog() !== null) {
      return;
    }
    event.preventDefault();
    this.rememberOpener(event);
    const { x, y } = menuPosition(event);
    this.menu.set({
      x,
      y,
      label: `Actions for ${this.title()}`,
      items: [
        { label: 'New folder', icon: LucideFolderPlus, action: () => this.openDialog({ type: 'create-folder' }) },
        { label: 'Upload files', icon: LucideUpload, action: () => this.openUpload() },
      ],
    });
  }

  private itemActions(target: BrowserItem): ContextMenuItem[] {
    const common: ContextMenuItem[] = [
      { label: 'Rename', icon: LucidePencil, action: () => this.openDialog({ type: 'rename', target }), separated: true },
      { label: 'Move to…', icon: LucideFolderInput, action: () => this.openDialog({ type: 'move', target }) },
      {
        label: 'Move to trash',
        icon: LucideTrash2,
        action: () => this.openDialog({ type: 'delete', target }),
        danger: true,
        separated: true,
      },
    ];

    if (target.kind === 'folder') {
      return [
        { label: 'Open', icon: LucideFolderOpen, action: () => this.router.navigate(['/files', target.item.id]) },
        ...common,
      ];
    }

    const file = target.item;
    const opening: ContextMenuItem[] = file.previewType
      ? [{ label: 'Preview', icon: LucideEye, action: () => this.openFile(file) }]
      : [];
    return [...opening, { label: 'Download', icon: LucideDownload, action: () => this.download(file) }, ...common];
  }

  // ---------- moving by dragging ----------

  protected onItemDragStart(event: DragEvent, item: BrowserItem): void {
    if (!event.dataTransfer || this.busy()) {
      event.preventDefault();
      return;
    }
    this.menu.set(null);
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData(ITEM_DRAG_TYPE, item.item.id);
    // Firefox only starts a drag that carries some data in a standard type.
    event.dataTransfer.setData('text/plain', item.item.name);
    this.draggedItem.set(item);
  }

  protected onItemDragEnd(): void {
    this.draggedItem.set(null);
    this.dropTarget.set(null);
  }

  protected isDragged(id: string): boolean {
    return this.draggedItem()?.item.id === id;
  }

  protected isDropTarget(folderId: string | null): boolean {
    return this.dropTarget() === (folderId ?? ROOT);
  }

  /** folderId null means "My files". */
  protected onTargetDragOver(event: DragEvent, folderId: string | null): void {
    if (!this.canMoveInto(folderId)) {
      return;
    }
    // Without preventDefault the browser doesn't allow dropping here.
    event.preventDefault();
    if (event.dataTransfer) {
      event.dataTransfer.dropEffect = 'move';
    }
    this.dropTarget.set(folderId ?? ROOT);
  }

  protected onTargetDragLeave(event: DragEvent): void {
    // dragleave also fires when the pointer goes onto a child of the target, which is still inside it.
    // Some browsers don't say where it went (null): then onDragOver below decides.
    const next = event.relatedTarget as Node | null;
    const target = event.currentTarget as HTMLElement;
    if (next && !target.contains(next)) {
      this.dropTarget.set(null);
    }
  }

  protected onTargetDrop(event: DragEvent, folderId: string | null): void {
    const item = this.draggedItem();
    if (!item || !this.canMoveInto(folderId)) {
      return;
    }
    event.preventDefault();
    this.onItemDragEnd();

    this.busy.set(true);
    this.actionError.set(null);
    this.api.move(item, folderId).subscribe({
      next: () => {
        this.busy.set(false);
        this.contents.reload();
      },
      error: (error) => {
        this.busy.set(false);
        this.actionError.set(problemMessage(error));
      },
    });
  }

  /** A folder can't go into itself, and dropping something where it already is does nothing. */
  private canMoveInto(folderId: string | null): boolean {
    const dragged = this.draggedItem();
    if (!dragged || this.busy()) {
      return false;
    }
    if (dragged.kind === 'folder' && dragged.item.id === folderId) {
      return false;
    }
    const currentParent = dragged.kind === 'folder' ? dragged.item.parentId : dragged.item.folderId;
    return (currentParent ?? null) !== folderId;
  }

  private canDropHere(): boolean {
    return this.contents.hasValue() && this.dialog() === null;
  }

  private run(request: Observable<unknown>, refreshUser = false): void {
    this.busy.set(true);
    this.dialogError.set(null);

    request.subscribe({
      next: () => {
        this.busy.set(false);
        this.dialog.set(null);
        this.contents.reload();
        if (refreshUser) {
          this.auth.loadCurrentUser().subscribe();
        }
      },
      error: (error) => {
        this.busy.set(false);
        this.dialogError.set(problemMessage(error));
      },
    });
  }
}