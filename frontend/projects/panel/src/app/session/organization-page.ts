import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { LucideChevronRight } from '@lucide/angular';
import { RlAlert, RlAuthLayout, RlAvatar, RlBadge, RlButton } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { pathForStep, SessionState } from '../api/session-state';
import { OrganizationMembership } from '../api/models';
import { initialsOf } from '../ui/initials';
import { roleLabel } from '../ui/labels';

const SWITCH_ERROR_MESSAGE = 'No pudimos cambiar de organización. Inténtalo de nuevo.';

@Component({
  selector: 'rl-organization-page',
  imports: [RouterLink, RlAlert, RlAuthLayout, RlAvatar, RlBadge, RlButton, LucideChevronRight],
  templateUrl: './organization-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationPage {
  private readonly api = inject(PanelApi);
  private readonly session = inject(SessionState);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roleLabel = roleLabel;
  protected readonly initialsOf = initialsOf;
  protected readonly organizations = this.session.organizations;
  protected readonly noAccess = computed(() => this.session.step() === 'NO_ORGANIZATION');
  protected readonly ready = computed(() => this.session.step() === 'READY');
  protected readonly currentId = computed(() => this.session.current()?.organizationId ?? null);
  protected readonly busyId = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected choose(organization: OrganizationMembership): void {
    if (this.busyId() !== null) {
      return;
    }
    if (organization.id === this.currentId()) {
      void this.router.navigateByUrl('/bandeja');
      return;
    }

    this.error.set(null);
    this.busyId.set(organization.id);
    this.api
      .chooseOrganization(organization.id)
      .pipe(
        finalize(() => this.busyId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (session) => {
          this.session.setSession(session);
          void this.router.navigateByUrl(pathForStep(session.step));
        },
        error: () => this.error.set(SWITCH_ERROR_MESSAGE),
      });
  }

  protected signOut(): void {
    void this.session.signOut();
  }
}
