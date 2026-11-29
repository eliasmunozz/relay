import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  LucideInbox,
  LucidePencil,
  LucidePlus,
  LucideSearch,
  LucideUserPlus,
} from '@lucide/angular';
import {
  RL_MENU,
  RlAlert,
  RlAvatar,
  RlBadge,
  RlBarItem,
  RlBarList,
  RlButton,
  RlColumnChart,
  RlConfirmDialog,
  RlControl,
  RlCount,
  RlDialog,
  RlEmptyState,
  RlField,
  RlFold,
  RlGrid,
  RlPage,
  RlSection,
  RlSplitBar,
  RlSplitSegment,
  RlSwitch,
  RlTag,
  RlToastService,
} from '@relay/shared';

/** Development only: every shared component on one page, to check them against the prototype. */
@Component({
  selector: 'rl-components-page',
  imports: [
    RL_MENU,
    RlAlert,
    RlAvatar,
    RlBadge,
    RlBarList,
    RlButton,
    RlColumnChart,
    RlConfirmDialog,
    RlControl,
    RlCount,
    RlDialog,
    RlEmptyState,
    RlField,
    RlFold,
    RlGrid,
    RlPage,
    RlSection,
    RlSplitBar,
    RlSwitch,
    RlTag,
    LucidePencil,
    LucidePlus,
    LucideSearch,
    LucideUserPlus,
  ],
  templateUrl: './components-page.html',
  styles: `
    .rl-row {
      margin-bottom: 14px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ComponentsPage {
  private readonly toasts = inject(RlToastService);
  protected readonly inboxIcon = LucideInbox;
  protected readonly dialogOpen = signal(false);
  protected readonly confirmOpen = signal(false);

  protected readonly barItems: readonly RlBarItem[] = [
    { label: 'Envíos y despacho', value: 48 },
    { label: 'Cambio o devolución', value: 27 },
    { label: 'Talla y color', value: 14 },
    { label: 'Pagos', value: 9 },
  ];
  protected readonly sentimentSegments: readonly RlSplitSegment[] = [
    { label: 'Positivo', value: 12, tone: 'positive' },
    { label: 'Neutral', value: 5, tone: 'neutral' },
    { label: 'Negativo', value: 3, tone: 'negative' },
  ];
  protected readonly emptySegments: readonly RlSplitSegment[] = [
    { label: 'Positivo', value: 0, tone: 'positive' },
    { label: 'Negativo', value: 0, tone: 'negative' },
  ];
  protected readonly weekItems: readonly RlBarItem[] = [
    { label: '31 ago', value: 18 },
    { label: '7 sep', value: 25 },
    { label: '14 sep', value: 0 },
    { label: '21 sep', value: 33 },
    { label: '28 sep', value: 21 },
    { label: '5 oct', value: 29 },
    { label: '12 oct', value: 40 },
    { label: '19 oct', value: 12 },
  ];
  protected readonly manyWeekItems: readonly RlBarItem[] = Array.from(
    { length: 14 },
    (_, index) => ({
      label: `S${index + 1}`,
      value: (index * 7) % 23,
    }),
  );

  protected toast(): void {
    this.toasts.show('Guardamos los cambios.');
  }
}
