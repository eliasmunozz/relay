import { CdkMenu, CdkMenuGroup, CdkMenuItemRadio, CdkMenuTrigger } from '@angular/cdk/menu';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { LucideStore } from '@lucide/angular';
import { RlButton, RlCount } from '@relay/shared';
import { InboxStore } from './inbox.store';

const ALL_SITES = 'Todos los sitios';

/** Filters the queue by site, with the conversations waiting in each one. */
@Component({
  selector: 'rl-site-filter',
  imports: [CdkMenuTrigger, CdkMenu, CdkMenuGroup, CdkMenuItemRadio, RlButton, RlCount, LucideStore],
  template: `
    <button
      type="button"
      rlButton="ghost"
      [cdkMenuTriggerFor]="menu"
      [attr.aria-label]="'Filtrar por sitio: ' + label()"
    >
      <svg lucideStore aria-hidden="true"></svg>
      <span class="rl-btn-label">{{ label() }}</span>
    </button>
    <ng-template #menu>
      <div class="rl-menu" cdkMenu aria-label="Sitios">
        <div cdkMenuGroup>
          <button
            type="button"
            class="rl-menu-item"
            cdkMenuItemRadio
            [cdkMenuItemChecked]="store.selectedSiteId() === null"
            (cdkMenuItemTriggered)="store.selectSite(null)"
          >
            {{ allSites }}
            <rl-count class="rl-menu-check" tone="warning" [value]="store.waitingTotal()" />
          </button>
          @for (company of store.companies(); track company.id) {
            @if (store.multiCompany()) {
              <div class="rl-menu-sep"></div>
              <div class="rl-menu-head" aria-hidden="true"><span>{{ company.name }}</span></div>
            }
            @for (site of company.sites; track site.id) {
              <button
                type="button"
                class="rl-menu-item"
                cdkMenuItemRadio
                [cdkMenuItemChecked]="store.selectedSiteId() === site.id"
                (cdkMenuItemTriggered)="store.selectSite(site.id)"
              >
                {{ site.name }}
                <rl-count
                  class="rl-menu-check"
                  tone="warning"
                  [value]="store.waitingBySite()[site.id] ?? 0"
                />
              </button>
            }
          }
        </div>
      </div>
    </ng-template>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SiteFilter {
  protected readonly store = inject(InboxStore);
  protected readonly allSites = ALL_SITES;
  protected readonly label = computed(() => {
    const siteId = this.store.selectedSiteId();
    return siteId === null ? ALL_SITES : (this.store.sitesById()[siteId]?.name ?? ALL_SITES);
  });
}
