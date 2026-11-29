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
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { PlatformApi } from '../api/platform-api';
import { InvitationView, Role } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem-detail';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { visibleFieldError } from './form-errors';
import { InvitationLink } from './invitation-link';
import { ROLE_LABELS, assignableRoles, emailErrorMessage } from './member-rules';

type InviteField = 'email' | 'role';
type ServerErrors = Partial<Record<InviteField, string>>;

const FIELDS: readonly InviteField[] = ['email', 'role'];
const GENERIC_ERROR = 'No pudimos crear la invitación. Inténtalo de nuevo.';

/** Invites a person by email; the link is shown once so it can be sent by hand. */
@Component({
  selector: 'rl-invitation-dialog',
  imports: [InvitationLink, ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './invitation-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InvitationDialog {
  readonly organizationId = input.required<string>();
  readonly ownerAllowed = input.required<boolean>();
  readonly created = output<InvitationView>();
  readonly closed = output<void>();

  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roles = computed(() => assignableRoles(this.ownerAllowed()));
  protected readonly roleLabels = ROLE_LABELS;
  protected readonly form = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    role: new FormControl<Role>('AGENT', { nonNullable: true, validators: [Validators.required] }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<ServerErrors>({});
  protected readonly formError = signal<string | null>(null);
  /** Set once the invitation exists; the dialog then shows the link instead of the form. */
  protected readonly link = signal<string | null>(null);

  protected fieldError(field: InviteField): string | null {
    return visibleFieldError(this.form.get(field), this.serverErrors()[field], (errors) => {
      if (field === 'email') {
        return emailErrorMessage(errors);
      }
      return 'Elige un rol.';
    });
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { email, role } = this.form.getRawValue();
    this.serverErrors.set({});
    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .createInvitation(this.organizationId(), { email: email.trim(), role })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (created) => {
          this.link.set(created.link);
          this.created.emit(created.invitation);
        },
        error: (error: unknown) => this.showServerError(error),
      });
  }

  private showServerError(error: unknown): void {
    const status = statusOf(error);
    const problem = problemOf(error);

    if (status === 409) {
      this.serverErrors.set({ email: problem.detail ?? GENERIC_ERROR });
      return;
    }
    if (status === 400) {
      const mapped = fieldErrorsOf(problem, FIELDS);
      if (Object.keys(mapped).length > 0) {
        this.serverErrors.set(mapped);
        return;
      }
      this.formError.set('Revisa los datos e inténtalo de nuevo.');
      return;
    }
    this.formError.set(GENERIC_ERROR);
  }
}
