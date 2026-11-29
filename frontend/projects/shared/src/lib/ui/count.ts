import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import type { RlCountTone } from './tone';

@Component({
  selector: 'rl-count',
  template: `{{ value() }}`,
  styleUrl: './count.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-tone]': 'tone()' },
})
export class RlCount {
  readonly value = input.required<number>();
  readonly tone = input<RlCountTone>('neutral');
}
