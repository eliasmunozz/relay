import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LucideCircleAlert, LucideCircleCheck, LucideDynamicIcon, LucideInfo, LucideTriangleAlert } from '@lucide/angular';

export type RlAlertTone = 'warning' | 'danger' | 'info' | 'success';

const ICONS = {
  warning: LucideTriangleAlert,
  danger: LucideCircleAlert,
  info: LucideInfo,
  success: LucideCircleCheck,
} as const;

/**
 * Message band with a colored edge. Errors are announced at once (`role="alert"`), the rest politely. An action
 * button goes in `[rlAlertAction]`.
 */
@Component({
  selector: 'rl-alert',
  imports: [LucideDynamicIcon],
  template: `
    <svg [lucideIcon]="icon()" [size]="20" aria-hidden="true"></svg>
    <div class="rl-alert-text"><ng-content /></div>
    <ng-content select="[rlAlertAction]" />
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '[attr.data-tone]': 'tone()',
    '[attr.role]': "tone() === 'danger' ? 'alert' : 'status'",
  },
})
export class RlAlert {
  readonly tone = input<RlAlertTone>('warning');
  protected readonly icon = computed(() => ICONS[this.tone()]);
}
