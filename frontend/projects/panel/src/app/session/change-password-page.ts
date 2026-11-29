import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { RlAlert, RlAuthLayout, RlButton, RlControl, RlField } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { PasswordChange } from '../api/models';
import { pathForStep, SessionState } from '../api/session-state';
import {
  confirmationMessage,
  newPasswordMessage,
  newPasswordValidators,
  passwordsMatch,
} from '../forms/password-rules';
import { PasswordMeter } from '../forms/password-meter';
import { failureMessage } from '../ui/messages';

const SAVE_ERROR_MESSAGE = 'No pudimos cambiar la contraseña. Inténtalo de nuevo.';

type FormField = 'currentPassword' | 'newPassword';

@Component({
  selector: 'rl-change-password-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    RlAlert,
    RlAuthLayout,
    RlButton,
    RlControl,
    RlField,
    PasswordMeter,
  ],
  templateUrl: './change-password-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChangePasswordPage {
  private readonly api = inject(PanelApi);
  private readonly session = inject(SessionState);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  /** A temporary password (set by someone else) must change before anything else; then no current password is asked. */
  protected readonly forced = this.session.step() === 'CHANGE_PASSWORD';
  protected readonly form = new FormGroup(
    {
      currentPassword: new FormControl('', {
        nonNullable: true,
        validators: this.forced ? [] : [Validators.required],
      }),
      newPassword: new FormControl('', {
        nonNullable: true,
        validators: newPasswordValidators(),
      }),
      confirmPassword: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required],
      }),
    },
    passwordsMatch,
  );
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<Partial<Record<FormField, string>>>({});
  protected readonly formError = signal<string | null>(null);

  protected currentPasswordError(): string | null {
    const control = this.form.controls.currentPassword;
    if (this.serverErrors().currentPassword) {
      return this.serverErrors().currentPassword ?? null;
    }
    return control.touched && control.hasError('required') ? 'Escribe tu contraseña actual.' : null;
  }

  protected newPasswordError(): string | null {
    const control = this.form.controls.newPassword;
    if (this.serverErrors().newPassword) {
      return this.serverErrors().newPassword ?? null;
    }
    return control.touched && control.invalid ? newPasswordMessage(control.errors ?? {}) : null;
  }

  protected confirmationError(): string | null {
    const control = this.form.controls.confirmPassword;
    if (!control.touched) {
      return null;
    }
    if (control.invalid) {
      return confirmationMessage(control.errors ?? {});
    }
    return this.form.hasError('mismatch') ? 'Las contraseñas no coinciden.' : null;
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { currentPassword, newPassword } = this.form.getRawValue();
    const change: PasswordChange = this.forced ? { newPassword } : { currentPassword, newPassword };

    this.formError.set(null);
    this.serverErrors.set({});
    this.submitting.set(true);
    this.api
      .changePassword(change)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (session) => {
          this.session.setSession(session);
          void this.router.navigateByUrl(pathForStep(session.step));
        },
        error: (error: unknown) => this.showError(error),
      });
  }

  protected signOut(): void {
    void this.session.signOut();
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400) {
      const errors = fieldErrorsOf(error, ['currentPassword', 'newPassword']);
      if (errors.currentPassword || errors.newPassword) {
        this.serverErrors.set(errors);
        return;
      }
    }
    this.formError.set(failureMessage(error, SAVE_ERROR_MESSAGE));
  }
}
