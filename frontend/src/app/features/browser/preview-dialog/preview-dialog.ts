import {
  Component,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  viewChild,
} from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import {
  LucideChevronLeft,
  LucideChevronRight,
  LucideDownload,
  LucideExternalLink,
  LucideFileX,
  LucideX,
} from '@lucide/angular';
import { FilesApiService } from '../../../core/files-api.service';
import { problemMessage } from '../../../core/http-errors';
import { FileResponse } from '../../../core/models';
import { FileSizePipe } from '../../../shared/file-size-pipe';

/**
 * Shows an image, PDF or text file over the page. The arrows (or the arrow keys) go to the
 * previous and next file of the folder that can also be previewed.
 */
@Component({
  selector: 'app-preview-dialog',
  imports: [
    FileSizePipe,
    LucideChevronLeft,
    LucideChevronRight,
    LucideDownload,
    LucideExternalLink,
    LucideFileX,
    LucideX,
  ],
  templateUrl: './preview-dialog.html',
  styleUrl: './preview-dialog.scss',
})
export class PreviewDialog {
  private readonly api = inject(FilesApiService);
  private readonly sanitizer = inject(DomSanitizer);

  /** The files the arrows move through, in the order the folder shows them. */
  readonly files = input.required<FileResponse[]>();
  readonly startId = input.required<string>();

  readonly download = output<FileResponse>();
  readonly closed = output<void>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  /** Starts at the file that was clicked, and changes with the arrows. */
  protected readonly index = linkedSignal(() =>
    Math.max(0, this.files().findIndex((file) => file.id === this.startId())),
  );

  protected readonly file = computed(() => this.files()[this.index()]);
  protected readonly hasPrevious = computed(() => this.index() > 0);
  protected readonly hasNext = computed(() => this.index() < this.files().length - 1);

  /** A temporary link to the file, asked to the API again each time the file changes. */
  protected readonly preview = rxResource({
    params: () => ({ id: this.file().id }),
    stream: ({ params }) => this.api.getPreviewUrl(params.id),
  });

  /** Angular only lets an iframe load a URL that has been marked as trusted. */
  protected readonly frameUrl = computed<SafeResourceUrl | null>(() => {
    const preview = this.preview.hasValue() ? this.preview.value() : null;
    return preview && preview.type !== 'IMAGE'
      ? this.sanitizer.bypassSecurityTrustResourceUrl(preview.url)
      : null;
  });

  protected readonly errorMessage = computed(() =>
    this.preview.error() ? problemMessage(this.preview.error()) : null,
  );

  constructor() {
    afterNextRender(() => this.dialog().nativeElement.showModal());
  }

  protected previous(): void {
    if (this.hasPrevious()) {
      this.index.update((index) => index - 1);
    }
  }

  protected next(): void {
    if (this.hasNext()) {
      this.index.update((index) => index + 1);
    }
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'ArrowLeft') {
      event.preventDefault();
      this.previous();
    } else if (event.key === 'ArrowRight') {
      event.preventDefault();
      this.next();
    }
  }

  protected close(): void {
    this.dialog().nativeElement.close();
  }

  /** A click on the dark area around the file closes the preview, like in most galleries. */
  protected onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget) {
      this.close();
    }
  }
}
