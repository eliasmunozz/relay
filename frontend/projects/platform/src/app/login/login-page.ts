import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { RlAlert, RlAuthLayout, RlButton, RlControl, RlField } from '@relay/shared';
import { AuthState } from '../api/auth-state';
import { PlatformApi } from '../api/platform-api';

@Component({
  selector: 'rl-login-page',
  imports: [ReactiveFormsModule, RlAlert, RlAuthLayout, RlButton, RlControl, RlField],
  templateUrl: './login-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginPage {
  private readonly api = inject(PlatformApi);
  private readonly auth = inject(AuthState);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    email: new FormControl('', {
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
    this.submitting.set(true);
    this.api
      .login(this.form.getRawValue())
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (session) => {
          this.auth.setSession(session.email);
          void this.router.navigateByUrl('/organizaciones');
        },
        error: (error: unknown) => {
          const wrongCredentials = error instanceof HttpErrorResponse && error.status === 401;
          this.error.set(
            wrongCredentials
              ? 'Correo o contraseña incorrectos.'
              : 'No pudimos conectar. Inténtalo de nuevo.',
          );
        },
      });
  }
}
