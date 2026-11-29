import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize, map } from 'rxjs';
import { RlAlert, RlAuthLayout, RlButton, RlControl, RlField } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { InvitationLookup } from '../api/models';
import {
  confirmationMessage,
  newPasswordMessage,
  newPasswordValidators,
  passwordsMatch,
} from '../forms/password-rules';
import { PasswordMeter } from '../forms/password-meter';
import { roleLabel } from '../ui/labels';
import { CONNECTION_MESSAGE, EXPIRED_LINK_MESSAGE, failureMessage } from '../ui/messages';
import { tokenFromFragment } from './link-token';

type Stage = 'loading' | 'ready' | 'expired' | 'failed';

/**
 * New users fill name and password (with confirmation). Existing users only type their current
 * password, so the form has no name and no confirmation for them.
 */
function buildForm(existingUser: boolean): FormGroup {
  return new FormGroup(
    {
      name: new FormControl('', {
        nonNullable: true,
        validators: existingUser ? [] : [Validators.required, Validators.pattern(/\S/)],
      }),
      newPassword: new FormControl('', {
        nonNullable: true,
        validators: existingUser ? [Validators.required] : newPasswordValidators(),
      }),
      confirmPassword: new FormControl('', {
        nonNullable: true,
        validators: existingUser ? [] : [Validators.required],
      }),
    },
    existingUser ? undefined : passwordsMatch,
  );
}

@Component({
  selector: 'rl-invitation-page',
  imports: [
    ReactiveFormsModule,
    RlAlert,
    RlAuthLayout,
    RlButton,
    RlControl,
    RlField,
    PasswordMeter,
  ],
  templateUrl: './invitation-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InvitationPage {
  private readonly api = inject(PanelApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly token = toSignal(inject(ActivatedRoute).fragment.pipe(map(tokenFromFragment)), {
    initialValue: null,
  });

  protected readonly expiredMessage = EXPIRED_LINK_MESSAGE;
  protected readonly roleLabel = roleLabel;
  protected readonly stage = signal<Stage>('loading');
  protected readonly invitation = signal<InvitationLookup | null>(null);
  protected readonly failure = signal<string>(CONNECTION_MESSAGE);
  protected form: FormGroup = buildForm(false);
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<{ name?: string; newPassword?: string }>({});
  protected readonly formError = signal<string | null>(null);

  constructor() {
    this.lookup();
  }

  protected newPasswordError(): string | null {
    const control = this.form.controls['newPassword'];
    return (
      this.serverErrors().newPassword ??
      (control.touched && control.invalid ? newPasswordMessage(control.errors ?? {}) : null)
    );
  }

  protected confirmationError(): string | null {
    const control = this.form.controls['confirmPassword'];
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
    const invitation = this.invitation();
    if (this.form.invalid || this.submitting() || token === null || invitation === null) {
      return;
    }

    const { name, newPassword } = this.form.getRawValue() as {
      name: string;
      newPassword: string;
    };
    this.formError.set(null);
    this.serverErrors.set({});
    this.submitting.set(true);
    this.api
      .acceptInvitation({
        token,
        name: invitation.existingUser ? undefined : name.trim(),
        password: newPassword,
      })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          const notice = invitation.existingUser
            ? 'Ya te agregamos a la organización. Ingresa con tu contraseña actual.'
            : 'Tu cuenta está lista. Ingresa con tu nueva contraseña.';
          void this.router.navigateByUrl('/ingresar', {
            state: { email: invitation.email, notice },
          });
        },
        error: (error: unknown) => this.showAcceptError(error),
      });
  }

  private lookup(): void {
    const token = this.token();
    if (token === null) {
      this.stage.set('expired');
      return;
    }
    this.api
      .lookupInvitation(token)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (invitation) => {
          this.form = buildForm(invitation.existingUser);
          this.invitation.set(invitation);
          this.stage.set('ready');
        },
        error: (error: unknown) => {
          if (statusOf(error) === 410) {
            this.stage.set('expired');
            return;
          }
          this.failure.set(failureMessage(error, CONNECTION_MESSAGE));
          this.stage.set('failed');
        },
      });
  }

  private showAcceptError(error: unknown): void {
    const status = statusOf(error);
    if (status === 410) {
      this.stage.set('expired');
      return;
    }
    if (status === 401) {
      this.serverErrors.set({ newPassword: 'La contraseña actual no es correcta.' });
      return;
    }
    if (status === 400) {
      const errors = fieldErrorsOf(error, ['name', 'password']);
      if (errors.name || errors.password) {
        this.serverErrors.set({ name: errors.name, newPassword: errors.password });
        return;
      }
    }
    this.formError.set(failureMessage(error, CONNECTION_MESSAGE));
  }
}
