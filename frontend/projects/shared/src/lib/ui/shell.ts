import { CdkTrapFocus } from '@angular/cdk/a11y';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  Directive,
  TemplateRef,
  computed,
  contentChild,
  forwardRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { NavigationEnd, Router, RouterLink } from '@angular/router';
import { LucideMenu } from '@lucide/angular';
import { filter } from 'rxjs';
import { RL_SHELL, RlShellSlots } from './shell-slots';
import { RlToasts } from './toast';

/** The top bar tools of a shell (organization, user menu), lent to every page's top bar. */
@Directive({ selector: 'ng-template[rlShellTools]' })
export class RlShellTools {
  readonly template = inject<TemplateRef<unknown>>(TemplateRef);
}

/**
 * App frame: the dark sidebar with the navigation and the main column where pages render. Up to 900px wide the
 * sidebar is a drawer, opened from the page's top bar. Content: `[rlShellNav]` (links and flyouts),
 * `[rlShellNavBottom]`, `[rlShellDrawer]` (shown only in the drawer) and the page (default slot).
 */
@Component({
  selector: 'rl-shell',
  imports: [CdkTrapFocus, RouterLink, RlToasts, LucideMenu],
  providers: [{ provide: RL_SHELL, useExisting: forwardRef(() => RlShell) }],
  template: `
    <aside
      class="rl-sidebar"
      [class.is-open]="drawerOpen()"
      [cdkTrapFocus]="drawerOpen()"
      [cdkTrapFocusAutoCapture]="drawerOpen()"
      (keydown.escape)="closeDrawer(true)"
    >
      <a
        class="rl-logo"
        [class.has-caption]="!!caption()"
        [routerLink]="homeLink()"
        aria-label="Relay, ir al inicio"
      >
        <span class="rl-logo-mark" aria-hidden="true">R</span>
        @if (caption()) {
          <span class="rl-logo-caption" aria-hidden="true">{{ caption() }}</span>
        }
      </a>
      <nav class="rl-nav" aria-label="Principal">
        <ng-content select="[rlShellNav]" />
        <div class="rl-nav-bottom"><ng-content select="[rlShellNavBottom]" /></div>
      </nav>
      <ng-content select="[rlShellDrawer]" />
    </aside>
    @if (drawerOpen()) {
      <button
        type="button"
        class="rl-scrim is-drawer"
        tabindex="-1"
        aria-label="Cerrar el menú"
        (click)="closeDrawer(true)"
      ></button>
    }
    <div class="rl-main"><ng-content /></div>
    <rl-toasts />

    <ng-template #start>
      <button
        type="button"
        class="rl-icon-btn rl-menu-toggle"
        aria-label="Abrir el menú"
        [attr.aria-expanded]="drawerOpen()"
        (click)="openDrawer($event)"
      >
        <svg lucideMenu [size]="22" aria-hidden="true"></svg>
      </button>
    </ng-template>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlShell implements RlShellSlots {
  readonly homeLink = input.required<string>();
  /** Shown under the logo ("Plataforma"). */
  readonly caption = input('');

  protected readonly drawerOpen = signal(false);
  private readonly tools = contentChild(RlShellTools);
  private opener: HTMLElement | null = null;

  readonly start = viewChild<TemplateRef<unknown>>('start');
  readonly end = computed(() => this.tools()?.template);

  constructor() {
    const subscription = inject(Router)
      .events.pipe(filter((event) => event instanceof NavigationEnd))
      .subscribe(() => this.closeDrawer(false));
    inject(DestroyRef).onDestroy(() => subscription.unsubscribe());
  }

  protected openDrawer(event: Event): void {
    this.opener = event.currentTarget instanceof HTMLElement ? event.currentTarget : null;
    this.drawerOpen.set(true);
  }

  protected closeDrawer(restoreFocus: boolean): void {
    if (!this.drawerOpen()) {
      return;
    }
    this.drawerOpen.set(false);
    if (restoreFocus) {
      this.opener?.focus();
    }
    this.opener = null;
  }
}
