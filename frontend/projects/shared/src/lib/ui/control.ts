import { Directive, input } from '@angular/core';

/** Square text input, select or textarea. Selects get the shared chevron. */
@Directive({
  selector: 'input[rlControl], select[rlControl], textarea[rlControl]',
  host: {
    class: 'rl-control',
    '[class.rl-control-sm]': "rlSize() === 'sm'",
  },
})
export class RlControl {
  readonly rlSize = input<'md' | 'sm'>('md');
}

/** A checkbox drawn as a switch. It stays a native checkbox, so forms bind to it as usual. */
@Directive({
  selector: 'input[type=checkbox][rlSwitch]',
  host: { class: 'rl-switch', role: 'switch' },
})
export class RlSwitch {}
