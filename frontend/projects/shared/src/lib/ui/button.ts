import { Directive, booleanAttribute, input } from '@angular/core';

export type RlButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'link';

/**
 * Button look on a native `<button>` or `<a>`, so routerLink, forms and focus keep working. An empty value is the
 * secondary button. Icon-only buttons need an `aria-label`.
 */
@Directive({
  selector: 'button[rlButton], a[rlButton]',
  host: {
    class: 'rl-btn',
    '[class.rl-btn-primary]': "variant() === 'primary'",
    '[class.rl-btn-secondary]': "variant() === 'secondary'",
    '[class.rl-btn-ghost]': "variant() === 'ghost'",
    '[class.rl-btn-danger]': "variant() === 'danger'",
    '[class.rl-btn-link]': "variant() === 'link'",
    '[class.rl-btn-sm]': "rlSize() === 'sm'",
    '[class.rl-btn-icon]': 'rlIconOnly()',
    '[class.rl-btn-block]': 'rlBlock()',
  },
})
export class RlButton {
  readonly rlButton = input<RlButtonVariant | ''>('');
  readonly rlSize = input<'md' | 'sm'>('md');
  readonly rlIconOnly = input(false, { transform: booleanAttribute });
  readonly rlBlock = input(false, { transform: booleanAttribute });

  protected variant(): RlButtonVariant {
    return this.rlButton() || 'secondary';
  }
}
