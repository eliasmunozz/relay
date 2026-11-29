import { ChangeDetectionStrategy, Component, booleanAttribute, input } from '@angular/core';
import { LucideCircleAlert } from '@lucide/angular';

/**
 * A form row: label on the left (on top when its `.rl-fields` column is narrow, or always with layout "stack"),
 * the control, help and error. The control is projected; it keeps its own id, `aria-invalid` and
 * `aria-describedby`, which point at `<for>-help` and `<for>-error`. A link next to the label goes in
 * `[rlFieldAside]`.
 */
@Component({
  selector: 'rl-field',
  imports: [LucideCircleAlert],
  template: `
    <div class="rl-field-label">
      @if (for()) {
        <label [attr.for]="for()">{{ label() }}@if (required()) {<span class="rl-req" aria-hidden="true">*</span>}</label>
      } @else {
        <span>{{ label() }}</span>
      }
      <ng-content select="[rlFieldAside]" />
    </div>
    <div class="rl-field-control">
      <ng-content />
      @if (help()) {
        <span class="rl-field-help" [id]="for() + '-help'">{{ help() }}</span>
      }
      @if (error()) {
        <span class="rl-field-error" [id]="for() + '-error'">
          <svg lucideCircleAlert [size]="14" aria-hidden="true"></svg>{{ error() }}
        </span>
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-layout]': 'layout()' },
})
export class RlField {
  readonly label = input.required<string>();
  /** Id of the projected control. */
  readonly for = input('');
  readonly help = input('');
  readonly error = input<string | null>(null);
  readonly required = input(false, { transform: booleanAttribute });
  readonly layout = input<'side' | 'stack'>('side');
}
