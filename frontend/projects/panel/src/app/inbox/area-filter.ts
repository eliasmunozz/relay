import { CdkMenu, CdkMenuGroup, CdkMenuItemRadio, CdkMenuTrigger } from '@angular/cdk/menu';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { LucideCheck, LucideLayers } from '@lucide/angular';
import { RlButton } from '@relay/shared';
import { InboxStore } from './inbox.store';

const ALL_AREAS = 'Todas las áreas';

/** An option of the filter. The null id is "all areas". */
interface AreaOption {
  readonly id: string | null;
  readonly name: string;
}

/** Filters the queue by area. The CDK menu handles the arrow keys, Escape and the focus. */
@Component({
  selector: 'rl-area-filter',
  imports: [CdkMenuTrigger, CdkMenu, CdkMenuGroup, CdkMenuItemRadio, RlButton, LucideCheck, LucideLayers],
  template: `
    <button
      type="button"
      rlButton="ghost"
      [cdkMenuTriggerFor]="menu"
      [attr.aria-label]="'Filtrar por área: ' + label()"
    >
      <svg lucideLayers aria-hidden="true"></svg>
      <span class="rl-btn-label">{{ label() }}</span>
    </button>
    <ng-template #menu>
      <div class="rl-menu" cdkMenu aria-label="Áreas">
        <div cdkMenuGroup>
          @for (option of options(); track option.id ?? 'all') {
            <button
              type="button"
              class="rl-menu-item"
              cdkMenuItemRadio
              [cdkMenuItemChecked]="option.id === store.areaId()"
              (cdkMenuItemTriggered)="store.selectArea(option.id)"
            >
              {{ option.name }}
              @if (option.id === store.areaId()) {
                <svg lucideCheck class="rl-menu-check" aria-hidden="true"></svg>
              }
            </button>
          }
        </div>
      </div>
    </ng-template>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AreaFilter {
  protected readonly store = inject(InboxStore);

  protected readonly options = computed<readonly AreaOption[]>(() => [
    { id: null, name: ALL_AREAS },
    ...this.store.teams().map((team) => ({ id: team.id, name: team.name })),
  ]);
  protected readonly label = computed(() => {
    const areaId = this.store.areaId();
    return areaId === null ? ALL_AREAS : (this.store.teamsById()[areaId]?.name ?? ALL_AREAS);
  });
}
