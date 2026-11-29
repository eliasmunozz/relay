import { ChangeDetectionStrategy, Component, booleanAttribute, computed, input } from '@angular/core';

export type RlBadgeTone = 'neutral' | 'success' | 'warning' | 'danger' | 'info' | 'accent';

/** Square status badge with a dot: the state reads by shape and color. */
@Component({
  selector: 'rl-badge',
  template: '<ng-content />',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '[attr.data-tone]': 'tone()',
    '[attr.data-plain]': "plain() ? '' : null",
  },
})
export class RlBadge {
  readonly tone = input<RlBadgeTone>('neutral');
  readonly plain = input(false, { transform: booleanAttribute });
}

export interface RlStatusLabel {
  readonly tone: RlBadgeTone;
  readonly label: string;
}

/** A badge for a status code, looked up in the page's map. Unknown codes show as they are. */
@Component({
  selector: 'rl-status',
  imports: [RlBadge],
  template: '<rl-badge [tone]="entry().tone">{{ entry().label }}</rl-badge>',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
})
export class RlStatus {
  readonly value = input.required<string>();
  readonly labels = input.required<Readonly<Record<string, RlStatusLabel>>>();

  protected readonly entry = computed<RlStatusLabel>(
    () => this.labels()[this.value()] ?? { tone: 'neutral', label: this.value() },
  );
}
