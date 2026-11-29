import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import type { RlTone } from './tone';

@Component({
  selector: 'rl-tag',
  template: `<ng-content />`,
  styleUrl: './tag.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-tone]': 'tone()' },
})
export class RlTag {
  readonly tone = input<RlTone>('neutral');
}
