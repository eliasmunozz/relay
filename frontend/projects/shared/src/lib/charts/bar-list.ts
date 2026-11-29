import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { barPercent, formatCount, formatShare } from './chart-math';

/** One bar: its label and its value. */
export interface RlBarItem {
  readonly label: string;
  readonly value: number;
}

interface BarRow {
  readonly label: string;
  readonly count: string;
  readonly percent: number;
  readonly share: string | null;
}

/**
 * Horizontal bars, one row per item, in the order given. Each bar is a share of the largest value. With a `total`,
 * each row also shows its share of it.
 */
@Component({
  selector: 'rl-bar-list',
  template: `
    @if (rows().length > 0) {
      <ul class="rl-bar-list">
        @for (row of rows(); track $index) {
          <li class="rl-bar-row">
            <span class="rl-bar-label" [title]="row.label">{{ row.label }}</span>
            <span class="rl-bar-track" aria-hidden="true"
              ><span
                class="rl-bar-fill"
                [style.width.%]="row.percent"
                [style.min-width.px]="row.percent > 0 ? 2 : 0"
              ></span
            ></span>
            <span class="rl-bar-value rl-num">{{ row.count }}</span>
            <span class="rl-bar-share rl-num">{{ row.share }}</span>
          </li>
        }
      </ul>
    } @else {
      <p class="rl-muted">{{ emptyText() }}</p>
    }
  `,
  styleUrl: './charts.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlBarList {
  readonly items = input.required<readonly RlBarItem[]>();
  /** When set, each row shows its share of this total. */
  readonly total = input<number | null>(null);
  readonly emptyText = input('Sin datos en este periodo.');

  protected readonly rows = computed<readonly BarRow[]>(() => {
    const items = this.items();
    const max = Math.max(0, ...items.map((item) => item.value));
    const total = this.total();
    return items.map((item) => ({
      label: item.label,
      count: formatCount(item.value),
      percent: barPercent(item.value, max),
      share: total === null ? null : formatShare(item.value, total),
    }));
  });
}
