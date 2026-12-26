import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { rxResource } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';
import {
  LucideDynamicIcon,
  LucideFolder,
  LucideRotateCcw,
  LucideTrash,
  LucideTrash2,
  LucideTriangleAlert,
  LucideX,
} from '@lucide/angular';
import { AuthService } from '../../../core/auth.service';
import { FilesApiService } from '../../../core/files-api.service';
import { problemMessage } from '../../../core/http-errors';
import { BrowserItem } from '../../../core/models';
import { ConfirmDialog } from '../../../shared/confirm-dialog/confirm-dialog';
import { ContextMenu, ContextMenuItem } from '../../../shared/context-menu/context-menu';
import { fileIcon } from '../../../shared/file-icon';
import { FileSizePipe } from '../../../shared/file-size-pipe';
import { Sidebar } from '../../browser/sidebar/sidebar';

const DAY_MS = 24 * 60 * 60 * 1000;

/** What the trash shows for each folder or file. */
interface TrashRow {
  target: BrowserItem;
  deletedAt: string;
  /** Whole days left before it is deleted for good (0 = today). */
  daysLeft: number;
}

type Confirmation = { type: 'delete'; target: BrowserItem } | { type: 'empty' };

interface OpenMenu {
  x: number;
  y: number;
  label: string;
  items: ContextMenuItem[];
}

/**
 * The trash: what was deleted in the last 30 days, newest first. Each thing can be restored
 * or deleted for good, and the whole trash can be emptied.
 */
@Component({
  selector: 'app-trash-page',
  imports: [
    DatePipe,
    FileSizePipe,
    Sidebar,
    ConfirmDialog,
    ContextMenu,
    LucideDynamicIcon,
    LucideFolder,
    LucideRotateCcw,
    LucideTrash,
    LucideTrash2,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './trash-page.html',
  styleUrl: './trash-page.scss',
})
export class TrashPage {
  private readonly api = inject(FilesApiService);
  private readonly auth = inject(AuthService);

  protected readonly trash = rxResource({ stream: () => this.api.getTrash() });
  protected readonly fileIcon = fileIcon;

  protected readonly retentionDays = computed(() => (this.trash.hasValue() ? this.trash.value().retentionDays : 30));

  /** Folders and files together, the most recently deleted first. */
  protected readonly rows = computed<TrashRow[]>(() => {
    if (!this.trash.hasValue()) {
      return [];
    }
    const { folders, files, retentionDays } = this.trash.value();
    const rows: TrashRow[] = [
      ...folders.map((item) => ({ target: { kind: 'folder', item } as BrowserItem, deletedAt: item.deletedAt! })),
      ...files.map((item) => ({ target: { kind: 'file', item } as BrowserItem, deletedAt: item.deletedAt! })),
    ].map((row) => ({ ...row, daysLeft: daysLeft(row.deletedAt, retentionDays) }));
    return rows.sort((a, b) => Date.parse(b.deletedAt) - Date.parse(a.deletedAt));
  });

  protected readonly isEmpty = computed(() => this.trash.hasValue() && this.rows().length === 0);

  protected readonly busyId = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly actionError = signal<string | null>(null);
  protected readonly dialogError = signal<string | null>(null);
  protected readonly confirmation = signal<Confirmation | null>(null);
  protected readonly menu = signal<OpenMenu | null>(null);

  protected readonly deleteTarget = computed(() => {
    const confirmation = this.confirmation();
    return confirmation?.type === 'delete' ? confirmation.target : null;
  });
  protected readonly isEmptying = computed(() => this.confirmation()?.type === 'empty');

  protected restore(target: BrowserItem): void {
    if (this.busyId()) {
      return;
    }
    this.busyId.set(target.item.id);
    this.actionError.set(null);
    this.api.restore(target).subscribe({
      next: () => {
        this.busyId.set(null);
        this.trash.reload();
      },
      error: (error) => {
        this.busyId.set(null);
        this.actionError.set(problemMessage(error));
      },
    });
  }

  protected askToDelete(target: BrowserItem): void {
    this.menu.set(null);
    this.dialogError.set(null);
    this.confirmation.set({ type: 'delete', target });
  }

  protected askToEmpty(): void {
    this.dialogError.set(null);
    this.confirmation.set({ type: 'empty' });
  }

  protected deleteForever(target: BrowserItem): void {
    this.runConfirmed(this.api.deleteForever(target));
  }

  protected empty(): void {
    this.runConfirmed(this.api.emptyTrash());
  }

  protected closeConfirmation(): void {
    if (!this.busy()) {
      this.confirmation.set(null);
    }
  }

  protected deleteMessage(target: BrowserItem): string {
    const what =
      target.kind === 'folder' ? `“${target.item.name}” and everything inside it` : `“${target.item.name}”`;
    return `${what} will be deleted forever. This can't be undone.`;
  }

  protected daysLeftText(row: TrashRow): string {
    if (row.daysLeft <= 0) {
      return 'Today';
    }
    return row.daysLeft === 1 ? 'In 1 day' : `In ${row.daysLeft} days`;
  }

  protected onContextMenu(event: MouseEvent, row: TrashRow): void {
    event.preventDefault();
    this.menu.set({
      x: event.clientX,
      y: event.clientY,
      label: `Actions for ${row.target.item.name}`,
      items: [
        { label: 'Restore', icon: LucideRotateCcw, action: () => this.restore(row.target) },
        {
          label: 'Delete forever',
          icon: LucideTrash2,
          action: () => this.askToDelete(row.target),
          danger: true,
          separated: true,
        },
      ],
    });
  }

  protected closeMenu(): void {
    this.menu.set(null);
  }

  /** Deleting for good gives space back, so the storage bar in the sidebar is refreshed too. */
  private runConfirmed(request: Observable<unknown>): void {
    this.busy.set(true);
    this.dialogError.set(null);
    request.subscribe({
      next: () => {
        this.busy.set(false);
        this.confirmation.set(null);
        this.trash.reload();
        this.auth.loadCurrentUser().subscribe();
      },
      error: (error) => {
        this.busy.set(false);
        this.dialogError.set(problemMessage(error));
      },
    });
  }
}

function daysLeft(deletedAt: string, retentionDays: number): number {
  const purgeAt = Date.parse(deletedAt) + retentionDays * DAY_MS;
  return Math.max(0, Math.ceil((purgeAt - Date.now()) / DAY_MS));
}
