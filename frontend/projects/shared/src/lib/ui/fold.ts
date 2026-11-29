import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { LucideChevronUp } from '@lucide/angular';

let nextId = 0;

/** A form block under a rule that folds away. The body stays in the DOM while folded. */
@Component({
  selector: 'rl-fold',
  imports: [LucideChevronUp],
  template: `
    <button
      type="button"
      class="rl-fold-head"
      [attr.aria-expanded]="open()"
      [attr.aria-controls]="bodyId"
      (click)="open.set(!open())"
    >
      <h2>
        {{ title() }}
        @if (sub()) {
          <span class="rl-sub">{{ sub() }}</span>
        }
      </h2>
      <svg lucideChevronUp [size]="20" aria-hidden="true"></svg>
    </button>
    <div class="rl-fold-body" [id]="bodyId" [hidden]="!open()"><ng-content /></div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlFold {
  readonly title = input.required<string>();
  readonly sub = input('');
  readonly open = model(true);
  protected readonly bodyId = `rl-fold-${nextId++}`;
}
