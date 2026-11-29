import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LucideCheck, LucideCircle } from '@lucide/angular';
import { PASSWORD_MAX_LENGTH, PASSWORD_MIN_LENGTH } from './password-rules';

/** Bars lit for a password: the length rule first, then length and variety beyond it. Only a guide. */
export function passwordStrength(value: string): number {
  if (value.length < PASSWORD_MIN_LENGTH || value.length > PASSWORD_MAX_LENGTH) {
    return value.length > 0 ? 1 : 0;
  }
  const kinds = [/[a-z]/, /[A-Z]/, /\d/, /[^A-Za-z\d]/].filter((kind) => kind.test(value)).length;
  return Math.min(4, 2 + (value.length >= 14 ? 1 : 0) + (kinds >= 3 ? 1 : 0));
}

/**
 * Meter and rule list under a new password field. The rule list carries `hintId`, so the field can point its
 * `aria-describedby` at it; the bars are decoration.
 */
@Component({
  selector: 'rl-password-meter',
  imports: [LucideCheck, LucideCircle],
  template: `
    <div class="rl-pw-meter" aria-hidden="true">
      @for (bar of bars; track bar) {
        <span [class.is-on]="bar < strength()"></span>
      }
    </div>
    <ul class="rl-pw-rules" [id]="hintId()">
      <li [class.is-ok]="lengthOk()">
        @if (lengthOk()) {
          <svg lucideCheck aria-hidden="true"></svg>
        } @else {
          <svg lucideCircle aria-hidden="true"></svg>
        }
        Entre {{ min }} y {{ max }} caracteres
      </li>
    </ul>
  `,
  styles: ':host { display: grid; gap: 6px; }',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PasswordMeter {
  readonly value = input('');
  readonly hintId = input.required<string>();

  protected readonly bars = [0, 1, 2, 3];
  protected readonly min = PASSWORD_MIN_LENGTH;
  protected readonly max = PASSWORD_MAX_LENGTH;
  protected readonly strength = computed(() => passwordStrength(this.value()));
  protected readonly lengthOk = computed(() => {
    const length = this.value().length;
    return length >= PASSWORD_MIN_LENGTH && length <= PASSWORD_MAX_LENGTH;
  });
}
