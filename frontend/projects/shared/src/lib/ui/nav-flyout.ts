import { CdkTrapFocus } from '@angular/cdk/a11y';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { LucideDynamicIcon, LucideIconInput, LucideX } from '@lucide/angular';
import { filter } from 'rxjs';
import { currentPath, isUnder } from './current-url';

let nextId = 0;

/**
 * A sidebar entry that opens a submenu next to the sidebar (Ajustes). The panel traps focus, closes with Escape,
 * the scrim, the close button or any link inside, and gives focus back to its trigger. Links go in the content:
 * `.rl-flyout-group` titles and `a.rl-flyout-link`.
 */
@Component({
  selector: 'rl-nav-flyout',
  imports: [CdkTrapFocus, LucideDynamicIcon, LucideX],
  template: `
    <button
      #trigger
      type="button"
      class="rl-nav-link"
      [class.is-current]="current()"
      [attr.aria-expanded]="open()"
      [attr.aria-controls]="panelId"
      (click)="open() ? close(true) : open.set(true)"
    >
      <svg [lucideIcon]="icon()" aria-hidden="true"></svg>
      <span>{{ label() }}</span>
    </button>
    @if (open()) {
      <button
        type="button"
        class="rl-scrim"
        tabindex="-1"
        aria-hidden="true"
        (click)="close(true)"
      ></button>
      <nav
        class="rl-flyout"
        [id]="panelId"
        [attr.aria-label]="label()"
        cdkTrapFocus
        [cdkTrapFocusAutoCapture]="true"
        (keydown.escape)="onEscape($event)"
        (click)="onPanelClick($event)"
      >
        <div class="rl-flyout-head">
          <span class="rl-flyout-title" aria-hidden="true">{{ label() }}</span>
          <button type="button" class="rl-flyout-close" aria-label="Cerrar" (click)="close(true)">
            <svg lucideX [size]="20" aria-hidden="true"></svg>
          </button>
        </div>
        <ng-content />
      </nav>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: block' },
})
export class RlNavFlyout {
  readonly label = input.required<string>();
  readonly icon = input.required<LucideIconInput>();
  /** The trigger reads as current on any page under this path. */
  readonly activePath = input('');

  protected readonly open = signal(false);
  protected readonly panelId = `rl-flyout-${nextId++}`;
  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');
  private readonly path = currentPath();
  protected readonly current = computed(
    () => !!this.activePath() && isUnder(this.path(), this.activePath()),
  );

  constructor() {
    const subscription = inject(Router)
      .events.pipe(filter((event) => event instanceof NavigationEnd))
      .subscribe(() => this.open.set(false));
    inject(DestroyRef).onDestroy(() => subscription.unsubscribe());
  }

  protected close(restoreFocus: boolean): void {
    this.open.set(false);
    if (restoreFocus) {
      this.trigger().nativeElement.focus();
    }
  }

  protected onEscape(event: Event): void {
    // The drawer around it listens to Escape too; only the flyout closes
    event.stopPropagation();
    this.close(true);
  }

  protected onPanelClick(event: Event): void {
    if (event.target instanceof Element && event.target.closest('a')) {
      this.open.set(false);
    }
  }
}
