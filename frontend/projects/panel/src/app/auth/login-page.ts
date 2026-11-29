import { Location } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { RlAlert, RlAuthLayout, RlButton, RlControl, RlField } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { statusOf } from '../api/problem';
import { pathForStep, SessionState } from '../api/session-state';
import { CONNECTION_MESSAGE, failureMessage } from '../ui/messages';

export const LOGIN_FAILED_MESSAGE = 'Correo o contraseña incorrectos.';

/** Email and notice that other pages pass with the navigation state (never in the URL). */
function prefillOf(location: Location): { email: string; notice: string | null } {
  const state: unknown = location.getState();
  if (typeof state !== 'object' || state === null) {
    return { email: '', notice: null };
  }
  const { email, notice } = state as { email?: unknown; notice?: unknown };
  return {
    email: typeof email === 'string' ? email : '',
    notice: typeof notice === 'string' ? notice : null,
  };
}

@Component({
  selector: 'rl-login-page',
  imports: [ReactiveFormsModule, RouterLink, RlAuthLayout, RlAlert, RlButton, RlControl, RlField],
  templateUrl: './login-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginPage {
  private readonly api = inject(PanelApi);
  private readonly session = inject(SessionState);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly prefill = prefillOf(inject(Location));

  protected readonly notice = signal<string | null>(this.prefill.notice);
  protected readonly form = new FormGroup({
    email: new FormControl(this.prefill.email, {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    this.error.set(null);
    this.notice.set(null);
    this.submitting.set(true);
    this.api
      .login(this.form.getRawValue())
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (session) => {
          this.session.setSession(session);
          void this.router.navigateByUrl(pathForStep(session.step));
        },
        error: (error: unknown) => {
          this.error.set(
            failureMessage(
              error,
              statusOf(error) === 401 ? LOGIN_FAILED_MESSAGE : CONNECTION_MESSAGE,
            ),
          );
        },
      });
  }
}
