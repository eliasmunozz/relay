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
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { PlatformApi } from '../api/platform-api';
import { MemberView } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem-detail';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { visibleFieldError } from './form-errors';
import { passwordErrorMessage, passwordValidators } from './member-rules';

type PasswordField = 'password';
type ServerErrors = Partial<Record<PasswordField, string>>;

const GENERIC_ERROR = 'No pudimos guardar la contraseña. Inténtalo de nuevo.';

/** Replaces the password of a member with a temporary one; the member must change it on next login. */
@Component({
  selector: 'rl-member-password-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './member-password-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MemberPasswordDialog {
  readonly organizationId = input.required<string>();
  readonly member = input.required<MemberView>();
  readonly done = output<void>();
  readonly closed = output<void>();

  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    password: new FormControl('', { nonNullable: true, validators: passwordValidators(true) }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<ServerErrors>({});
  protected readonly formError = signal<string | null>(null);

  protected fieldError(): string | null {
    return visibleFieldError(
      this.form.controls.password,
      this.serverErrors().password,
      passwordErrorMessage,
    );
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { password } = this.form.getRawValue();
    this.serverErrors.set({});
    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .setMemberPassword(this.organizationId(), this.member().id, password)
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => this.done.emit(),
        error: (error: unknown) => this.showServerError(error),
      });
  }

  private showServerError(error: unknown): void {
    const problem = problemOf(error);
    const status = statusOf(error);

    if (status === 400) {
      const mapped = fieldErrorsOf(problem, ['password'] as const);
      if (mapped.password) {
        this.serverErrors.set(mapped);
        return;
      }
    }
    // A 409 explains why the password cannot change here (the person belongs to other organizations).
    this.formError.set(status === 409 && problem.detail ? problem.detail : GENERIC_ERROR);
  }
}
