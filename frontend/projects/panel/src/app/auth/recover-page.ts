import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { RlAlert, RlAuthLayout, RlButton, RlControl, RlField } from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { CONNECTION_MESSAGE, failureMessage } from '../ui/messages';

/** Same text whether or not the email has an account, so the page does not reveal who has one. */
export const RECOVER_SENT_MESSAGE = 'Si el correo existe, te enviamos un enlace.';

@Component({
  selector: 'rl-recover-page',
  imports: [ReactiveFormsModule, RouterLink, RlAlert, RlAuthLayout, RlButton, RlControl, RlField],
  templateUrl: './recover-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RecoverPage {
  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
  });
  protected readonly sentMessage = RECOVER_SENT_MESSAGE;
  protected readonly submitting = signal(false);
  protected readonly sent = signal(false);
  protected readonly error = signal<string | null>(null);

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    this.error.set(null);
    this.submitting.set(true);
    this.api
      .requestPasswordReset(this.form.getRawValue().email)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => this.sent.set(true),
        error: (error: unknown) => this.error.set(failureMessage(error, CONNECTION_MESSAGE)),
      });
  }
}
