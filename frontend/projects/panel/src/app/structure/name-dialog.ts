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
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable, finalize } from 'rxjs';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { failureMessage } from '../ui/messages';

export const NAME_MAX_LENGTH = 120;
const SAVE_ERROR_MESSAGE = 'No pudimos guardar el cambio. Inténtalo de nuevo.';

/** Creates or renames one name (a company or an area). The parent provides the request. */
@Component({
  selector: 'rl-name-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './name-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NameDialog implements OnInit {
  readonly title = input.required<string>();
  readonly label = input.required<string>();
  readonly actionLabel = input.required<string>();
  readonly initialName = input('');
  /** Runs the request with the trimmed name. */
  readonly save = input.required<(name: string) => Observable<unknown>>();
  readonly saved = output<void>();
  readonly closed = output<void>();

  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(NAME_MAX_LENGTH),
      ],
    }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverError = signal<string | null>(null);
  protected readonly formError = signal<string | null>(null);

  constructor() {
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.serverError.set(null);
    });
  }

  ngOnInit(): void {
    this.form.controls.name.setValue(this.initialName());
  }

  protected nameError(): string | null {
    const serverError = this.serverError();
    if (serverError) {
      return serverError;
    }
    const control = this.form.controls.name;
    if (!control.touched || control.valid) {
      return null;
    }
    const errors = control.errors ?? {};
    if (errors['required'] || errors['pattern']) {
      return 'Escribe el nombre.';
    }
    return `Usa como máximo ${NAME_MAX_LENGTH} caracteres.`;
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    this.formError.set(null);
    this.submitting.set(true);
    this.save()(this.form.getRawValue().name.trim())
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => this.saved.emit(),
        error: (error: unknown) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const status = statusOf(error);
    if (status === 400) {
      const message = fieldErrorsOf(error, ['name']).name;
      if (message) {
        this.serverError.set(message);
        return;
      }
    }
    if (status === 409) {
      this.serverError.set(problemOf(error).detail ?? SAVE_ERROR_MESSAGE);
      return;
    }
    this.formError.set(failureMessage(error, SAVE_ERROR_MESSAGE));
  }
}
