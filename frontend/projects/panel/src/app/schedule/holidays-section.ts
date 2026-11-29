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
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import {
  RlAlert,
  RlButton,
  RlConfirmDialog,
  RlControl,
  RlField,
  RlGrid,
  RlSection,
} from '@relay/shared';
import { finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import { Holiday } from '../api/models';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { failureMessage } from '../ui/messages';
import {
  HOLIDAY_NAME_MAX_LENGTH,
  HolidayField,
  holidayDayLabel,
  holidayErrors,
  sortHolidays,
} from './schedule-rules';

const ADD_ERROR_MESSAGE = 'No pudimos agregar el feriado. Inténtalo de nuevo.';
const DELETE_ERROR_MESSAGE = 'No pudimos eliminar el feriado. Inténtalo de nuevo.';

/** The holidays of a company: the list by date, a form to add one, and a confirmation to delete. */
@Component({
  selector: 'rl-holidays-section',
  imports: [
    ReactiveFormsModule,
    RlAlert,
    RlButton,
    RlConfirmDialog,
    RlControl,
    RlField,
    RlGrid,
    RlSection,
  ],
  templateUrl: './holidays-section.html',
  styleUrl: './holidays-section.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HolidaysSection {
  readonly companyId = input.required<string>();
  readonly holidays = input.required<readonly Holiday[]>();
  readonly added = output<Holiday>();
  readonly removed = output<Holiday>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly sorted = computed(() => sortHolidays(this.holidays()));
  protected readonly nameMaxLength = HOLIDAY_NAME_MAX_LENGTH;
  protected readonly dayLabel = holidayDayLabel;

  protected readonly form = new FormGroup({
    day: new FormControl('', { nonNullable: true }),
    name: new FormControl('', { nonNullable: true }),
  });
  protected readonly saving = signal(false);
  protected readonly clientErrors = signal<Partial<Record<HolidayField, string>>>({});
  protected readonly serverErrors = signal<Partial<Record<HolidayField, string>>>({});
  protected readonly formError = signal<string | null>(null);

  protected readonly pendingDelete = signal<Holiday | null>(null);
  protected readonly deleteBusy = signal(false);
  protected readonly deleteError = signal<string | null>(null);

  constructor() {
    // Any edit clears the messages: they describe the values that were sent.
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.clientErrors.set({});
      this.serverErrors.set({});
      this.formError.set(null);
    });
  }

  protected fieldError(field: HolidayField): string | null {
    return this.serverErrors()[field] ?? this.clientErrors()[field] ?? null;
  }

  protected submit(): void {
    if (this.saving()) {
      return;
    }

    const { day, name } = this.form.getRawValue();
    const errors = holidayErrors({ day, name });
    if (Object.keys(errors).length > 0) {
      this.clientErrors.set(errors);
      return;
    }

    this.saving.set(true);
    this.api
      .createHoliday(this.companyId(), { day, name: name.trim() })
      .pipe(
        finalize(() => this.saving.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (holiday) => {
          this.form.reset({ day: '', name: '' });
          this.added.emit(holiday);
        },
        error: (error: unknown) => this.showAddError(error),
      });
  }

  protected askDelete(holiday: Holiday): void {
    this.deleteError.set(null);
    this.pendingDelete.set(holiday);
  }

  protected confirmDelete(): void {
    const holiday = this.pendingDelete();
    if (holiday === null || this.deleteBusy()) {
      return;
    }

    this.deleteBusy.set(true);
    this.api
      .deleteHoliday(holiday.id)
      .pipe(
        finalize(() => this.deleteBusy.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.pendingDelete.set(null);
          this.removed.emit(holiday);
        },
        error: () => {
          this.pendingDelete.set(null);
          this.deleteError.set(DELETE_ERROR_MESSAGE);
        },
      });
  }

  private showAddError(error: unknown): void {
    if (statusOf(error) === 400) {
      const errors = fieldErrorsOf(error, ['day', 'name']);
      if (Object.keys(errors).length > 0) {
        this.serverErrors.set(errors);
        return;
      }
    }
    this.formError.set(failureMessage(error, ADD_ERROR_MESSAGE));
  }
}
