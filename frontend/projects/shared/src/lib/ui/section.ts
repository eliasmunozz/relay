import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/**
 * A titled block of a page. With `headingId` it is a region named by its title. Actions next to the title go in
 * `[rlSectionAside]`.
 */
@Component({
  selector: 'rl-section',
  imports: [NgTemplateOutlet],
  template: `
    <div class="rl-section-title">
      @if (level() === 3) {
        <h3 [id]="headingId() || null">
          {{ title() }}<ng-container [ngTemplateOutlet]="subline" />
        </h3>
      } @else {
        <h2 [id]="headingId() || null">
          {{ title() }}<ng-container [ngTemplateOutlet]="subline" />
        </h2>
      }
      <ng-template #subline>
        @if (sub()) {
          <span class="rl-sub">{{ sub() }}</span>
        }
      </ng-template>
      <ng-content select="[rlSectionAside]" />
    </div>
    <ng-content />
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '[attr.role]': "headingId() ? 'region' : null",
    '[attr.aria-labelledby]': 'headingId() || null',
  },
})
export class RlSection {
  readonly title = input.required<string>();
  readonly sub = input('');
  readonly headingId = input('');
  /** Heading level: 3 for a section nested in another. */
  readonly level = input<2 | 3>(2);
}
