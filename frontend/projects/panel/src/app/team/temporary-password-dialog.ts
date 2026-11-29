import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import { MemberView } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';
import { PASSWORD_HINT, newPasswordMessage, newPasswordValidators } from '../forms/password-rules';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { failureMessage } from '../ui/messages';

const PASSWORD_ERROR_MESSAGE = 'No pudimos asignar la contraseña. Inténtalo de nuevo.';

@Component({
  selector: 'rl-temporary-password-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './temporary-password-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TemporaryPasswordDialog {
  readonly member = input.required<MemberView>();
  readonly saved = output<void>();
  readonly closed = output<void>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly passwordHint = PASSWORD_HINT;
  protected readonly form = new FormGroup({
    password: new FormControl('', { nonNullable: true, validators: newPasswordValidators() }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverError = signal<string | null>(null);
  protected readonly formError = signal<string | null>(null);

  constructor() {
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.serverError.set(null);
    });
  }

  protected passwordError(): string | null {
    if (this.serverError()) {
      return this.serverError();
    }
    const control = this.form.controls.password;
    return control.touched && control.invalid ? newPasswordMessage(control.errors ?? {}) : null;
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .setTemporaryPassword(this.member().id, this.form.getRawValue().password)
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
      const password = fieldErrorsOf(error, ['password']).password;
      if (password) {
        this.serverError.set(password);
        return;
      }
    }
    if (status === 409) {
      this.formError.set(problemOf(error).detail ?? PASSWORD_ERROR_MESSAGE);
      return;
    }
    this.formError.set(failureMessage(error, PASSWORD_ERROR_MESSAGE));
  }
}
