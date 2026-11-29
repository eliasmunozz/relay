import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { RlAlert, RlButton, RlControl, RlField, RlPage, RlPageNav, RlSection } from '@relay/shared';
import { Subscription, finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import { CompanySchedule, CompanyView, Holiday, StructureView, TeamHours } from '../api/models';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { failureMessage } from '../ui/messages';
import { SettingsNav } from '../settings/settings-nav';
import { AreaHours } from './area-hours';
import { HolidaysSection } from './holidays-section';
import { sortHolidays, timeZoneOptions } from './schedule-rules';

const LOAD_ERROR_MESSAGE = 'No pudimos cargar el horario.';
const ZONE_ERROR_MESSAGE = 'No pudimos guardar la zona horaria. Inténtalo de nuevo.';

/** Hours per area, holidays and time zone, for OWNER and ADMIN. */
@Component({
  selector: 'rl-schedule-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    AreaHours,
    HolidaysSection,
    RlAlert,
    RlButton,
    RlControl,
    RlField,
    RlPage,
    RlPageNav,
    RlSection,
    SettingsNav,
  ],
  templateUrl: './schedule-page.html',
  styleUrl: './schedule-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SchedulePage {
  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);
  private scheduleRequest: Subscription | null = null;

  protected readonly loadError = LOAD_ERROR_MESSAGE;
  protected readonly structure = signal<StructureView | null>(null);
  protected readonly companies = computed<readonly CompanyView[]>(
    () => this.structure()?.companies ?? [],
  );
  /** The company the page shows: the one picked, otherwise the first one. */
  private readonly pickedCompanyId = signal<string | null>(null);
  protected readonly company = computed<CompanyView | null>(
    () =>
      this.companies().find((company) => company.id === this.pickedCompanyId()) ??
      this.companies()[0] ??
      null,
  );

  protected readonly schedule = signal<CompanySchedule | null>(null);
  protected readonly zoneOptions = computed(() => {
    const schedule = this.schedule();
    return schedule ? timeZoneOptions(schedule.timeZone) : [];
  });
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);

  protected readonly zoneForm = new FormGroup({
    timeZone: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });
  protected readonly savingZone = signal(false);
  protected readonly zoneError = signal<string | null>(null);

  constructor() {
    this.zoneForm.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.zoneError.set(null);
    });
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.api
      .structure()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (structure) => {
          this.structure.set(structure);
          this.loadSchedule();
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  protected selectCompany(companyId: string): void {
    if (companyId === this.company()?.id) {
      return;
    }
    this.pickedCompanyId.set(companyId);
    this.clearMessages();
    this.loadSchedule();
  }

  protected saveTimeZone(): void {
    const company = this.company();
    if (company === null || this.schedule() === null || this.savingZone()) {
      return;
    }

    const { timeZone } = this.zoneForm.getRawValue();
    this.clearMessages();
    this.savingZone.set(true);
    this.api
      .updateTimeZone(company.id, timeZone)
      .pipe(
        finalize(() => this.savingZone.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (saved) => {
          this.schedule.update((schedule) =>
            schedule ? { ...schedule, timeZone: saved.timeZone } : schedule,
          );
          this.notice.set('Guardamos la zona horaria.');
        },
        error: (error: unknown) => {
          if (statusOf(error) === 400) {
            const message = fieldErrorsOf(error, ['timeZone']).timeZone;
            if (message) {
              this.zoneError.set(message);
              return;
            }
          }
          this.actionError.set(failureMessage(error, ZONE_ERROR_MESSAGE));
        },
      });
  }

  protected onTeamSaved(updated: TeamHours): void {
    this.schedule.update((schedule) =>
      schedule
        ? {
            ...schedule,
            teams: schedule.teams.map((team) => (team.teamId === updated.teamId ? updated : team)),
          }
        : schedule,
    );
    this.notice.set(`Guardamos el horario de ${updated.teamName}.`);
  }

  protected onHolidayAdded(holiday: Holiday): void {
    this.schedule.update((schedule) =>
      schedule
        ? { ...schedule, holidays: sortHolidays([...schedule.holidays, holiday]) }
        : schedule,
    );
    this.notice.set('Agregamos el feriado.');
  }

  protected onHolidayRemoved(holiday: Holiday): void {
    this.schedule.update((schedule) =>
      schedule
        ? { ...schedule, holidays: schedule.holidays.filter((item) => item.id !== holiday.id) }
        : schedule,
    );
    this.notice.set('Eliminamos el feriado.');
  }

  /** Fetches the schedule of the company on show; a newer request replaces an older one. */
  private loadSchedule(): void {
    const company = this.company();
    this.scheduleRequest?.unsubscribe();
    this.schedule.set(null);
    if (company === null) {
      this.loading.set(false);
      return;
    }

    this.loading.set(true);
    this.loadFailed.set(false);
    this.scheduleRequest = this.api
      .schedule(company.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (schedule) => {
          this.schedule.set(schedule);
          this.zoneForm.reset({ timeZone: schedule.timeZone });
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  private clearMessages(): void {
    this.notice.set(null);
    this.actionError.set(null);
  }
}
