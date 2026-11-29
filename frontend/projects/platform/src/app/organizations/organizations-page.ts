import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { LucideChevronDown, LucidePlus, LucideSearch } from '@lucide/angular';
import {
  RL_MENU,
  RlAlert,
  RlBadge,
  RlButton,
  RlConfirmDialog,
  RlControl,
  RlEmptyState,
  RlGrid,
  RlPage,
} from '@relay/shared';
import { PlatformApi } from '../api/platform-api';
import { OrganizationSummary } from '../api/models';
import { REACTIVATE_MESSAGE, SUSPEND_MESSAGE } from './organization-rules';

@Component({
  selector: 'rl-organizations-page',
  imports: [
    DatePipe,
    RouterLink,
    RL_MENU,
    RlAlert,
    RlBadge,
    RlButton,
    RlConfirmDialog,
    RlControl,
    RlEmptyState,
    RlGrid,
    RlPage,
    LucideChevronDown,
    LucidePlus,
    LucideSearch,
  ],
  templateUrl: './organizations-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationsPage {
  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly suspendMessage = SUSPEND_MESSAGE;
  protected readonly reactivateMessage = REACTIVATE_MESSAGE;
  protected readonly organizations = signal<OrganizationSummary[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly actionError = signal<string | null>(null);
  /** Search text: filters the organizations by name or identifier, on the client. */
  protected readonly query = signal('');
  protected readonly visibleOrganizations = computed(() => {
    const term = this.query().trim().toLocaleLowerCase('es');
    if (!term) {
      return this.organizations();
    }
    return this.organizations().filter(
      (organization) =>
        organization.name.toLocaleLowerCase('es').includes(term) ||
        organization.slug.includes(term),
    );
  });
  /** Organization waiting for the confirmation dialog. */
  protected readonly statusTarget = signal<OrganizationSummary | null>(null);
  protected readonly busyId = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.api
      .listOrganizations()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (organizations) => {
          this.organizations.set(organizations);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  protected onSearch(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }

  protected isActive(organization: OrganizationSummary): boolean {
    return organization.status === 'ACTIVE';
  }

  protected askStatusChange(organization: OrganizationSummary): void {
    this.actionError.set(null);
    this.statusTarget.set(organization);
  }

  protected confirmStatusChange(organization: OrganizationSummary): void {
    const suspending = this.isActive(organization);
    const request = suspending
      ? this.api.suspendOrganization(organization.id)
      : this.api.reactivateOrganization(organization.id);

    this.actionError.set(null);
    this.busyId.set(organization.id);
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (updated) => {
        this.organizations.update((list) =>
          list.map((item) => (item.id === updated.id ? updated : item)),
        );
        this.busyId.set(null);
        this.statusTarget.set(null);
      },
      error: () => {
        this.busyId.set(null);
        this.statusTarget.set(null);
        this.actionError.set(
          suspending
            ? 'No pudimos suspender la organización. Inténtalo de nuevo.'
            : 'No pudimos reactivar la organización. Inténtalo de nuevo.',
        );
      },
    });
  }
}
