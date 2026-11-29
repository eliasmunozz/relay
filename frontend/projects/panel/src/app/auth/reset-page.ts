import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { toSignal, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize, map } from 'rxjs';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { RlAlert, RlAuthLayout, RlButton, RlControl, RlField } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { PasswordMeter } from '../forms/password-meter';
import {
  confirmationMessage,
  newPasswordMessage,
  newPasswordValidators,
  passwordsMatch,
} from '../forms/password-rules';
import { CONNECTION_MESSAGE, EXPIRED_LINK_MESSAGE, failureMessage } from '../ui/messages';
import { tokenFromFragment } from './link-token';

@Component({
  selector: 'rl-reset-page',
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
  templateUrl: './reset-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ResetPage {
  private readonly api = inject(PanelApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly token = toSignal(inject(ActivatedRoute).fragment.pipe(map(tokenFromFragment)), {
    initialValue: null,
  });

  protected readonly expiredMessage = EXPIRED_LINK_MESSAGE;
  protected readonly form = new FormGroup(
    {
      newPassword: new FormControl('', { nonNullable: true, validators: newPasswordValidators() }),
      confirmPassword: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required],
      }),
    },
    passwordsMatch,
  );
  /** Without a token in the link, the page shows the same message as an expired link. */
  protected readonly expired = signal(false);
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<{ newPassword?: string }>({});
  protected readonly formError = signal<string | null>(null);

  constructor() {
    this.expired.set(this.token() === null);
  }

  protected newPasswordError(): string | null {
    const control = this.form.controls.newPassword;
    return (
      this.serverErrors().newPassword ??
      (control.touched && control.invalid ? newPasswordMessage(control.errors ?? {}) : null)
    );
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
    const token = this.token();
    if (this.form.invalid || this.submitting() || token === null) {
      return;
    }

    this.formError.set(null);
    this.serverErrors.set({});
    this.submitting.set(true);
    this.api
      .confirmPasswordReset({ token, newPassword: this.form.getRawValue().newPassword })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          void this.router.navigateByUrl('/ingresar', {
            state: { notice: 'Tu contraseña se cambió. Ingresa con la nueva.' },
          });
        },
        error: (error: unknown) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const status = statusOf(error);
    if (status === 410) {
      this.expired.set(true);
      return;
    }
    if (status === 400) {
      const errors = fieldErrorsOf(error, ['newPassword']);
      if (errors.newPassword) {
        this.serverErrors.set(errors);
        return;
      }
    }
    this.formError.set(failureMessage(error, CONNECTION_MESSAGE));
  }
}
