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
import { CreatedMember, Role } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem-detail';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { visibleFieldError } from './form-errors';
import {
  ROLE_LABELS,
  assignableRoles,
  emailErrorMessage,
  passwordErrorMessage,
  passwordValidators,
} from './member-rules';
import { NAME_MAX_LENGTH } from './organization-rules';

type CreateField = 'name' | 'email' | 'role' | 'password';
type ServerErrors = Partial<Record<CreateField, string>>;

const FIELDS: readonly CreateField[] = ['name', 'email', 'role', 'password'];
const GENERIC_ERROR = 'No pudimos crear el usuario. Inténtalo de nuevo.';

/** Adds a person to the organization with a temporary password, or creates the account. */
@Component({
  selector: 'rl-member-create-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './member-create-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MemberCreateDialog {
  readonly organizationId = input.required<string>();
  readonly ownerAllowed = input.required<boolean>();
  readonly created = output<CreatedMember>();
  readonly closed = output<void>();

  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roles = computed(() => assignableRoles(this.ownerAllowed()));
  protected readonly roleLabels = ROLE_LABELS;
  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.maxLength(NAME_MAX_LENGTH),
        Validators.pattern(/\S/),
      ],
    }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    role: new FormControl<Role>('AGENT', { nonNullable: true, validators: [Validators.required] }),
    password: new FormControl('', { nonNullable: true, validators: passwordValidators(true) }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<ServerErrors>({});
  protected readonly formError = signal<string | null>(null);

  protected fieldError(field: CreateField): string | null {
    return visibleFieldError(this.form.get(field), this.serverErrors()[field], (errors) => {
      if (field === 'name') {
        return errors['maxlength']
          ? `El nombre no puede tener más de ${NAME_MAX_LENGTH} caracteres.`
          : 'Escribe un nombre.';
      }
      if (field === 'email') {
        return emailErrorMessage(errors);
      }
      if (field === 'password') {
        return passwordErrorMessage(errors);
      }
      return 'Elige un rol.';
    });
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { name, email, role, password } = this.form.getRawValue();
    this.serverErrors.set({});
    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .createMember(this.organizationId(), {
        name: name.trim(),
        email: email.trim(),
        role,
        password,
      })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (created) => this.created.emit(created),
        error: (error: unknown) => this.showServerError(error),
      });
  }

  private showServerError(error: unknown): void {
    const status = statusOf(error);
    const problem = problemOf(error);

    if (status === 409) {
      this.serverErrors.set({
        email: problem.detail ?? 'Esa persona ya es miembro de la organización.',
      });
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
