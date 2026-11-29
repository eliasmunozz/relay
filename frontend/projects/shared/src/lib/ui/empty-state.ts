import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { LucideDynamicIcon, LucideIconInput } from '@lucide/angular';

/** Nothing to show yet: icon, title, a line of text and an optional action. */
@Component({
  selector: 'rl-empty-state',
  imports: [LucideDynamicIcon],
  template: `
    @if (icon(); as icon) {
      <svg [lucideIcon]="icon" aria-hidden="true"></svg>
    }
    <h2>{{ title() }}</h2>
    @if (text()) {
      <p>{{ text() }}</p>
    }
    <ng-content />
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-size]': 'size()' },
})
export class RlEmptyState {
  readonly title = input.required<string>();
  readonly text = input('');
  readonly icon = input<LucideIconInput | null>(null);
  readonly size = input<'md' | 'sm'>('md');
}
