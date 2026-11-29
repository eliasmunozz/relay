import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { RlCount } from './count';
import { currentPath, isUnder } from './current-url';

export interface RlSideNavLink {
  readonly label: string;
  readonly link: string;
  readonly count?: number;
  /** Other paths that belong to this link (a channel belongs to its site's structure). */
  readonly also?: readonly string[];
}

/** Vertical list of a section's pages; on narrow screens, a row of tabs that scrolls. */
@Component({
  selector: 'rl-side-nav',
  imports: [RouterLink, RlCount],
  template: `
    <div class="rl-side-nav-title" aria-hidden="true">{{ title() }}</div>
    @for (item of links(); track item.link) {
      <a
        class="rl-side-nav-link"
        [routerLink]="item.link"
        [attr.aria-current]="isCurrent(item) ? 'page' : null"
      >
        {{ item.label }}
        @if (item.count) {
          <rl-count [value]="item.count" tone="info" />
        }
      </a>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'navigation', '[attr.aria-label]': 'title()' },
})
export class RlSideNav {
  readonly title = input.required<string>();
  readonly links = input.required<readonly RlSideNavLink[]>();
  private readonly path = currentPath();

  protected isCurrent(item: RlSideNavLink): boolean {
    const path = this.path();
    return [item.link, ...(item.also ?? [])].some((prefix) => isUnder(path, prefix));
  }
}
