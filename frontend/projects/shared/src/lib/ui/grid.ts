import { Directive, booleanAttribute, input } from '@angular/core';

/**
 * Data table: dark header, alternate rows. With `cards`, it turns into one card per row when its `.rl-grid-scroll`
 * wrapper is narrow; each cell then shows its `data-label`, `.rl-card-title` heads the card, `.rl-card-actions`
 * closes it and `.rl-hide-card` hides.
 */
@Directive({
  selector: 'table[rlGrid]',
  host: { class: 'rl-grid', '[attr.data-cards]': "cards() ? '' : null" },
})
export class RlGrid {
  readonly cards = input(false, { transform: booleanAttribute });
}
