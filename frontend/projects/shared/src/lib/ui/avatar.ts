import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import type { RlPresence, RlTone } from './tone';

/** Square initials. With `presence`, a dot in the corner (decorative: say the state in text too). */
@Component({
  selector: 'rl-avatar',
  template: `{{ initials() }}`,
  styleUrl: './avatar.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    'aria-hidden': 'true',
    '[attr.data-tone]': 'tone()',
    '[attr.data-size]': 'size()',
    '[attr.data-presence]': 'presence()',
  },
})
export class RlAvatar {
  readonly initials = input.required<string>();
  readonly tone = input<RlTone>('neutral');
  readonly size = input<'sm' | 'md' | 'lg'>('md');
  readonly presence = input<RlPresence | null>(null);
}
