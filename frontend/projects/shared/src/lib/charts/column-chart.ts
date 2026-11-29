import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RlBarItem } from './bar-list';
import { barPercent, formatCount, labelStep } from './chart-math';

const EMPTY_TEXT = 'Sin datos en este periodo.';

interface Column {
  readonly label: string;
  /** The x label written under the column, or nothing when the label is thinned out. */
  readonly tick: string;
  readonly count: string;
  readonly description: string;
  readonly percent: number;
}

interface AxisTick {
  readonly position: number;
  readonly label: string;
}

/**
 * Vertical columns, one per item, in the order given, on a scale from zero to the largest value. Each column is
 * focusable and says its value; a data table for screen readers sits beside the chart.
 */
@Component({
  selector: 'rl-column-chart',
  template: `
    @if (columns().length > 0) {
      <div class="rl-column-chart">
        <div class="rl-column-axis" aria-hidden="true">
          @for (tick of ticks(); track tick.position) {
            <span class="rl-column-tick" [style.bottom.%]="tick.position">{{ tick.label }}</span>
          }
        </div>
        <div class="rl-column-body">
          <div class="rl-column-plot">
            @for (tick of ticks(); track tick.position) {
              <span
                class="rl-column-gridline"
                [class.rl-column-baseline]="tick.position === 0"
                [style.bottom.%]="tick.position"
                aria-hidden="true"
              ></span>
            }
            <ul class="rl-column-bars" [style.grid-template-columns]="gridColumns()">
              @for (column of columns(); track $index) {
                <li class="rl-column-cell">
                  <span
                    class="rl-column-hit"
                    tabindex="0"
                    role="img"
                    [attr.aria-label]="column.description"
                  >
                    <span
                      class="rl-column-bar"
                      [style.height.%]="column.percent"
                      [style.min-height.px]="column.percent > 0 ? 2 : 0"
                      ><span class="rl-column-tip" aria-hidden="true">{{
                        column.description
                      }}</span></span
                    >
                  </span>
                </li>
              }
            </ul>
          </div>
          <ul
            class="rl-column-labels"
            aria-hidden="true"
            [style.grid-template-columns]="gridColumns()"
          >
            @for (column of columns(); track $index) {
              <li>{{ column.tick }}</li>
            }
          </ul>
        </div>
      </div>

      <table class="rl-sr-only">
        <caption>
          Datos del gráfico:
          {{
            valueLabel()
          }}
        </caption>
        <thead>
          <tr>
            <th scope="col">Periodo</th>
            <th scope="col">Cantidad</th>
          </tr>
        </thead>
        <tbody>
          @for (column of columns(); track $index) {
            <tr>
              <th scope="row">{{ column.label }}</th>
              <td>{{ column.count }}</td>
            </tr>
          }
        </tbody>
      </table>
    } @else {
      <p class="rl-muted">{{ emptyText }}</p>
    }
  `,
  styleUrl: './charts.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlColumnChart {
  readonly items = input.required<readonly RlBarItem[]>();
  /** What the value counts, for the tooltips and labels: "conversaciones". */
  readonly valueLabel = input('conversaciones');

  protected readonly emptyText = EMPTY_TEXT;
  private readonly top = computed(() => Math.max(0, ...this.items().map((item) => item.value)));

  protected readonly gridColumns = computed(() => `repeat(${this.items().length}, minmax(0, 1fr))`);

  /** Zero, half and the largest value, from the bottom up. */
  protected readonly ticks = computed<readonly AxisTick[]>(() => [
    { position: 0, label: formatCount(0) },
    { position: 50, label: formatCount(Math.round(this.top() / 2)) },
    { position: 100, label: formatCount(this.top()) },
  ]);

  protected readonly columns = computed<readonly Column[]>(() => {
    const items = this.items();
    const step = labelStep(items.length);
    const unit = this.valueLabel();
    return items.map((item, index) => {
      const count = formatCount(item.value);
      return {
        label: item.label,
        tick: index % step === 0 ? item.label : '',
        count,
        description: `${item.label}: ${count} ${unit}`,
        percent: barPercent(item.value, this.top()),
      };
    });
  });
}
