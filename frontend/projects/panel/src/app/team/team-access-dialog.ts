import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import { CompanyView, MemberView } from '../api/models';
import { RlAlert, RlButton, RlDialog } from '@relay/shared';
import { failureMessage } from '../ui/messages';
import {
  AreaSelection,
  accessFromSelection,
  grantOf,
  selectionFromAccess,
  setSiteAccess,
  TeamGrant,
  setWholeTeam,
} from './team-access';

const SAVE_ERROR_MESSAGE = 'No pudimos guardar las áreas. Inténtalo de nuevo.';

/** Chooses the areas (and, when wanted, the sites) an agent can work on. */
@Component({
  selector: 'rl-team-access-dialog',
  imports: [RlAlert, RlButton, RlDialog],
  templateUrl: './team-access-dialog.html',
  styleUrl: './team-access-dialog.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TeamAccessDialog implements OnInit {
  readonly member = input.required<MemberView>();
  readonly companies = input.required<readonly CompanyView[]>();
  readonly saved = output<MemberView>();
  readonly closed = output<void>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly selection = signal<AreaSelection>({});
  protected readonly submitting = signal(false);
  protected readonly formError = signal<string | null>(null);

  ngOnInit(): void {
    this.selection.set(selectionFromAccess(this.member().teamAccess));
  }

  protected grantFor(teamId: string): TeamGrant {
    return grantOf(this.selection(), teamId);
  }

  /** Site choices show when the company has several sites, or when the area already has some. */
  protected showSites(company: CompanyView, teamId: string): boolean {
    return company.sites.length > 1 || this.grantFor(teamId).siteIds.length > 0;
  }

  protected setWhole(teamId: string, event: Event): void {
    const checked = (event.target as HTMLInputElement).checked;
    this.selection.update((current) => setWholeTeam(current, teamId, checked));
  }

  protected setSite(teamId: string, siteId: string, event: Event): void {
    const checked = (event.target as HTMLInputElement).checked;
    this.selection.update((current) => setSiteAccess(current, teamId, siteId, checked));
  }

  protected save(): void {
    if (this.submitting()) {
      return;
    }

    const access = accessFromSelection(this.selection(), this.companies());
    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .setMemberTeamAccess(this.member().id, access)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => this.saved.emit(updated),
        error: (error: unknown) => this.formError.set(failureMessage(error, SAVE_ERROR_MESSAGE)),
      });
  }
}
