import {
  Component,
  ElementRef,
  afterRenderEffect,
  input,
  output,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { LucideDynamicIcon, LucideIconInput } from '@lucide/angular';

export interface ContextMenuItem {
  label: string;
  icon: LucideIconInput;
  action: () => void;
  danger?: boolean;
  /** Draws a line above the item, to group related actions. */
  separated?: boolean;
}

/** Space kept between the menu and the edges of the window, in pixels. */
const EDGE_GAP = 8;

/**
 * The menu that opens with the right mouse button (or a long press on Android, or the menu key).
 * It opens where it was asked, moved inside the window if it doesn't fit, and closes after
 * choosing an item, with Escape, or with a click, scroll or resize anywhere else.
 */
@Component({
  selector: 'app-context-menu',
  imports: [LucideDynamicIcon],
  templateUrl: './context-menu.html',
  styleUrl: './context-menu.scss',
  host: {
    '(document:pointerdown)': 'onPointerDownAnywhere($event)',
    '(document:keydown.escape)': 'closed.emit()',
    '(window:resize)': 'closed.emit()',
    '(window:blur)': 'closed.emit()',
    '(document:scroll)': 'closed.emit()',
  },
})
export class ContextMenu {
  readonly x = input.required<number>();
  readonly y = input.required<number>();
  readonly label = input.required<string>();
  readonly items = input.required<ContextMenuItem[]>();

  readonly closed = output<void>();

  private readonly menu = viewChild.required<ElementRef<HTMLElement>>('menu');
  private readonly buttons = viewChildren<ElementRef<HTMLButtonElement>>('item');

  /** Where the menu is really drawn: the asked point, or moved so it stays inside the window. */
  protected readonly left = signal(0);
  protected readonly top = signal(0);
  protected readonly ready = signal(false);

  constructor() {
    // Runs after the menu is drawn, and again whenever it is opened somewhere else while still open.
    afterRenderEffect(() => {
      const x = this.x();
      const y = this.y();
      this.items();
      const { width, height } = this.menu().nativeElement.getBoundingClientRect();
      const maxLeft = window.innerWidth - width - EDGE_GAP;
      const maxTop = window.innerHeight - height - EDGE_GAP;
      // If it doesn't fit below or to the right, it opens above or to the left of the point.
      this.left.set(Math.max(EDGE_GAP, x > maxLeft ? x - width : x));
      this.top.set(Math.max(EDGE_GAP, y > maxTop ? y - height : y));
      this.ready.set(true);
      this.buttons()[0]?.nativeElement.focus();
    });
  }

  protected choose(item: ContextMenuItem): void {
    this.closed.emit();
    item.action();
  }

  /** Up and down arrows move between the items, like in the menus of the operating system. */
  protected onKeydown(event: KeyboardEvent): void {
    const buttons = this.buttons().map((ref) => ref.nativeElement);
    const current = buttons.indexOf(document.activeElement as HTMLButtonElement);
    let next: number | null = null;

    if (event.key === 'ArrowDown') {
      next = (current + 1) % buttons.length;
    } else if (event.key === 'ArrowUp') {
      next = (current - 1 + buttons.length) % buttons.length;
    } else if (event.key === 'Home') {
      next = 0;
    } else if (event.key === 'End') {
      next = buttons.length - 1;
    } else if (event.key === 'Tab') {
      this.closed.emit();
      return;
    }

    if (next !== null) {
      event.preventDefault();
      buttons[next].focus();
    }
  }

  protected onPointerDownAnywhere(event: PointerEvent): void {
    if (!this.menu().nativeElement.contains(event.target as Node)) {
      this.closed.emit();
    }
  }
}
