import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { LucideX } from '@lucide/angular';
import { RlAlert, RlBadge, RlButton, RlControl, RlField } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { TeamHours } from '../api/models';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { failureMessage } from '../ui/messages';
import {
  DraftRange,
  MAX_RANGES_PER_DAY,
  WEEKDAYS,
  WORKDAYS,
  addDraftRange,
  copyDayRanges,
  daySummaries,
  draftDay,
  draftError,
  draftFromRanges,
  removeDraftRange,
  rangesOfDraft,
} from './schedule-rules';

const SAVE_ERROR_MESSAGE = 'No pudimos guardar el horario. Inténtalo de nuevo.';

/**
 * The hours of one area: the saved ranges by day, and an editor for them. Saving sends the whole
 * list of the area; the parent gets the updated area through `saved`.
 */
@Component({
  selector: 'rl-area-hours',
  imports: [LucideX, RlAlert, RlBadge, RlButton, RlControl, RlField],
  templateUrl: './area-hours.html',
  styleUrl: './area-hours.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AreaHours {
  readonly team = input.required<TeamHours>();
  readonly saved = output<TeamHours>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly weekdays = WEEKDAYS;
  protected readonly maxRanges = MAX_RANGES_PER_DAY;
  protected readonly hasRanges = computed(() => this.team().ranges.length > 0);
  /** Every weekday, Monday first, with its times; a day without ranges has none. */
  protected readonly week = computed(() => {
    const times = new Map(daySummaries(this.team().ranges).map((day) => [day.weekday, day.times]));
    return WEEKDAYS.map((day) => ({ ...day, times: times.get(day.value) ?? [] }));
  });

  protected readonly editing = signal(false);
  protected readonly rows = signal<DraftRange[]>([]);
  protected readonly mondayFilled = computed(() => draftDay(this.rows(), 1).length > 0);
  protected readonly saving = signal(false);
  /** Problem found before sending, or the server's message for the ranges. */
  protected readonly rangesError = signal<string | null>(null);
  protected readonly formError = signal<string | null>(null);

  protected startEditing(): void {
    this.rows.set(draftFromRanges(this.team().ranges));
    this.rangesError.set(null);
    this.formError.set(null);
    this.editing.set(true);
  }

  protected cancelEditing(): void {
    if (!this.saving()) {
      this.editing.set(false);
    }
  }

  protected rowsOf(weekday: number): DraftRange[] {
    return draftDay(this.rows(), weekday);
  }

  protected inputId(row: DraftRange, field: 'opens' | 'closes'): string {
    return `area-${this.team().teamId}-${row.key}-${field}`;
  }

  protected addRange(weekday: number): void {
    this.changed();
    this.rows.update((rows) => addDraftRange(rows, weekday));
  }

  protected removeRange(key: number): void {
    this.changed();
    this.rows.update((rows) => removeDraftRange(rows, key));
  }

  protected setTime(key: number, field: 'opens' | 'closes', event: Event): void {
    const value = (event.target as HTMLInputElement).value;
    this.changed();
    this.rows.update((rows) =>
      rows.map((row) => (row.key === key ? { ...row, [field]: value } : row)),
    );
  }

  /** "Atiende siempre": the draft has no ranges, so the area attends at any time once saved. */
  protected clearRanges(): void {
    this.changed();
    this.rows.set([]);
  }

  protected copyMonday(): void {
    this.changed();
    this.rows.update((rows) =>
      copyDayRanges(
        rows,
        1,
        WORKDAYS.filter((day) => day !== 1),
      ),
    );
  }

  protected save(): void {
    if (this.saving()) {
      return;
    }

    const problem = draftError(this.rows());
    if (problem !== null) {
      this.rangesError.set(problem);
      return;
    }

    this.rangesError.set(null);
    this.formError.set(null);
    this.saving.set(true);
    this.api
      .updateTeamHours(this.team().teamId, rangesOfDraft(this.rows()))
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (ranges) => {
          this.saving.set(false);
          this.editing.set(false);
          this.saved.emit({ ...this.team(), ranges });
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.showError(error);
        },
      });
  }

  /** Any change clears the messages: they describe the draft that was sent. */
  private changed(): void {
    this.rangesError.set(null);
    this.formError.set(null);
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400) {
      const message = fieldErrorsOf(error, ['ranges']).ranges;
      if (message) {
        this.rangesError.set(message);
        return;
      }
    }
    if (statusOf(error) === 404) {
      this.formError.set('No encontramos esta área. Recarga la página.');
      return;
    }
    this.formError.set(failureMessage(error, SAVE_ERROR_MESSAGE));
  }
}
