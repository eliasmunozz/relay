import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, Directive, booleanAttribute, contentChild, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideArrowLeft } from '@lucide/angular';
import { RlButton } from './button';
import { RL_SHELL } from './shell-slots';

/** Marks the vertical navigation projected next to a page's content. */
@Directive({ selector: '[rlPageNav]' })
export class RlPageNav {}

/**
 * A page inside a shell: the title in the top bar (next to the shell's tools), the sticky action bar, the content
 * and the footer. The action bar takes `[rlPageMeta]` (text and badges, left) and `[rlPageActions]` (buttons,
 * right). `flush` pages (the inbox) fill the screen and scroll inside.
 */
@Component({
  selector: 'rl-page',
  imports: [NgTemplateOutlet, RouterLink, RlButton, LucideArrowLeft],
  template: `
    <header class="rl-topbar">
      @if (shell?.start(); as start) {
        <ng-container [ngTemplateOutlet]="start" />
      }
      <h1 class="rl-page-title">{{ title() }}</h1>
      @if (shell?.end(); as end) {
        <div class="rl-topbar-tools"><ng-container [ngTemplateOutlet]="end" /></div>
      }
    </header>
    @if (bar()) {
      <div class="rl-actionbar">
        @if (backLink(); as link) {
          <a rlButton="ghost" [routerLink]="link"><svg lucideArrowLeft aria-hidden="true"></svg><span class="rl-btn-label">{{ backLabel() }}</span></a>
        }
        <div class="rl-actionbar-meta"><ng-content select="[rlPageMeta]" /></div>
        <div class="rl-actions"><ng-content select="[rlPageActions]" /></div>
      </div>
    }
    <div [class]="flush() ? 'rl-flush' : 'rl-content'" [class.has-nav]="!!nav()">
      <ng-content select="[rlPageNav]" />
      <div class="rl-content-body"><ng-content /></div>
    </div>
    @if (!flush()) {
      <footer class="rl-footer">
        <span>© {{ year }} Relay<span class="rl-hide-phone">. Atención al cliente para tiendas en línea</span>.</span>
      </footer>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-flush]': "flush() ? '' : null" },
})
export class RlPage {
  readonly title = input.required<string>();
  readonly backLink = input<string | readonly unknown[] | null>(null);
  readonly backLabel = input('Volver');
  readonly flush = input(false, { transform: booleanAttribute });
  readonly bar = input(true, { transform: booleanAttribute });

  protected readonly shell = inject(RL_SHELL, { optional: true });
  protected readonly nav = contentChild(RlPageNav);
  protected readonly year = new Date().getFullYear();
}
