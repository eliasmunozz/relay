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
import { PanelApi } from '../api/panel-api';
import { CreatedMember, ManagedRole } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';
import { PASSWORD_HINT, newPasswordMessage, newPasswordValidators } from '../forms/password-rules';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { roleLabel } from '../ui/labels';
import { failureMessage } from '../ui/messages';

type Field = 'name' | 'email' | 'role' | 'password';

const CREATE_ERROR_MESSAGE = 'No pudimos crear el usuario. Inténtalo de nuevo.';
const DUPLICATE_MEMBER_MESSAGE = 'Esa persona ya es miembro de la organización.';

@Component({
  selector: 'rl-create-member-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './create-member-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CreateMemberDialog {
  readonly roles = input.required<readonly ManagedRole[]>();
  readonly created = output<CreatedMember>();
  readonly closed = output<void>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roleLabel = roleLabel;
  protected readonly passwordHelp = `${PASSWORD_HINT} La persona deberá cambiarla al entrar por primera vez.`;
  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/)],
    }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    role: new FormControl<ManagedRole>('AGENT', {
      nonNullable: true,
      validators: [Validators.required],
    }),
    password: new FormControl('', { nonNullable: true, validators: newPasswordValidators() }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<Partial<Record<Field, string>>>({});
  protected readonly formError = signal<string | null>(null);

  constructor() {
    // Any edit clears the server errors: they describe the values that were sent.
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.serverErrors.set({});
    });
  }

  protected fieldError(field: Field): string | null {
    const serverError = this.serverErrors()[field];
    if (serverError) {
      return serverError;
    }
    const control = this.form.controls[field];
    if (!control.touched || control.valid) {
      return null;
    }
    return clientMessage(field, control.errors ?? {});
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { name, email, role, password } = this.form.getRawValue();
    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .createMember({ name: name.trim(), email: email.trim(), role, password })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (result) => this.created.emit(result),
        error: (error: unknown) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const status = statusOf(error);
    if (status === 400) {
      const errors = fieldErrorsOf(error, ['name', 'email', 'role', 'password']);
      if (Object.keys(errors).length > 0) {
        this.serverErrors.set(errors);
        return;
      }
    }
    if (status === 409) {
      this.serverErrors.set({ email: problemOf(error).detail ?? DUPLICATE_MEMBER_MESSAGE });
      return;
    }
    this.formError.set(failureMessage(error, CREATE_ERROR_MESSAGE));
  }
}

function clientMessage(field: Field, errors: Record<string, unknown>): string {
  switch (field) {
    case 'name':
      return 'Escribe el nombre.';
    case 'email':
      return errors['required']
        ? 'Escribe el correo electrónico.'
        : 'Revisa el formato del correo electrónico.';
    case 'role':
      return 'Elige un rol.';
    case 'password':
      return newPasswordMessage(errors);
  }
}
