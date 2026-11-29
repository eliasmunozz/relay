import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { formatCount, formatShare } from './chart-math';

export type RlSplitTone = 'positive' | 'neutral' | 'negative';

/** One part of a split: its label, its count and its tone. */
export interface RlSplitSegment {
  readonly label: string;
  readonly value: number;
  readonly tone: RlSplitTone;
}

interface LegendItem {
  readonly label: string;
  readonly tone: RlSplitTone;
  readonly count: string;
  readonly share: string;
}

const EMPTY_TEXT = 'Sin datos en este periodo.';

/**
 * One bar cut in parts by share, with a legend that gives every part its count and percentage. The legend is the
 * accessible content; the bar is decoration.
 */
@Component({
  selector: 'rl-split-bar',
  template: `
    @if (total() > 0) {
      <div class="rl-split-bar" aria-hidden="true">
        @for (part of parts(); track $index) {
          <span
            class="rl-split-part"
            [attr.data-tone]="part.tone"
            [style.flex-grow]="part.value"
          ></span>
        }
      </div>
    } @else {
      <p class="rl-muted">{{ emptyText }}</p>
    }
    <ul class="rl-split-legend">
      @for (item of legend(); track $index) {
        <li class="rl-split-item">
          <span class="rl-split-swatch" [attr.data-tone]="item.tone" aria-hidden="true"></span>
          {{ item.label }} <span class="rl-num">{{ item.count }}</span> ·
          <span class="rl-num">{{ item.share }}</span>
        </li>
      }
    </ul>
  `,
  styleUrl: './charts.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlSplitBar {
  readonly segments = input.required<readonly RlSplitSegment[]>();

  protected readonly emptyText = EMPTY_TEXT;
  protected readonly total = computed(() =>
    this.segments().reduce((sum, segment) => sum + segment.value, 0),
  );
  /** Zero parts are left out of the bar; the legend keeps them. */
  protected readonly parts = computed(() => this.segments().filter((segment) => segment.value > 0));
  protected readonly legend = computed<readonly LegendItem[]>(() => {
    const total = this.total();
    return this.segments().map((segment) => ({
      label: segment.label,
      tone: segment.tone,
      count: formatCount(segment.value),
      share: formatShare(segment.value, total),
    }));
  });
}
