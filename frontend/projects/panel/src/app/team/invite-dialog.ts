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
import { InvitationView, ManagedRole } from '../api/models';
import { problemOf, statusOf } from '../api/problem';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { roleLabel } from '../ui/labels';
import { failureMessage } from '../ui/messages';

const INVITE_ERROR_MESSAGE = 'No pudimos crear la invitación. Inténtalo de nuevo.';
const DUPLICATE_MEMBER_MESSAGE = 'Esa persona ya es miembro de la organización.';
const MANUAL_COPY_MESSAGE = 'Selecciona el enlace y cópialo.';

@Component({
  selector: 'rl-invite-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './invite-dialog.html',
  styleUrl: './invite-dialog.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InviteDialog {
  readonly roles = input.required<readonly ManagedRole[]>();
  readonly invited = output<InvitationView>();
  readonly closed = output<void>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roleLabel = roleLabel;
  protected readonly form = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    role: new FormControl<ManagedRole>('AGENT', {
      nonNullable: true,
      validators: [Validators.required],
    }),
  });
  protected readonly submitting = signal(false);
  protected readonly formError = signal<string | null>(null);
  /** Set once the invitation exists: the dialog then shows the link instead of the form. */
  protected readonly link = signal<string | null>(null);
  protected readonly copyMessage = signal<string | null>(null);

  protected emailError(): string | null {
    const control = this.form.controls.email;
    if (!control.touched || control.valid) {
      return null;
    }
    return control.hasError('required')
      ? 'Escribe el correo electrónico.'
      : 'Revisa el formato del correo electrónico.';
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { email, role } = this.form.getRawValue();
    this.formError.set(null);
    this.submitting.set(true);
    this.api
      .createInvitation({ email: email.trim(), role })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: ({ invitation, link }) => {
          this.link.set(link);
          this.invited.emit(invitation);
        },
        error: (error: unknown) => {
          this.formError.set(
            statusOf(error) === 409
              ? (problemOf(error).detail ?? DUPLICATE_MEMBER_MESSAGE)
              : failureMessage(error, INVITE_ERROR_MESSAGE),
          );
        },
      });
  }

  protected copy(field: HTMLInputElement): void {
    const link = this.link();
    if (link === null) {
      return;
    }
    field.select();
    const clipboard = navigator.clipboard;
    if (!clipboard) {
      this.copyMessage.set(MANUAL_COPY_MESSAGE);
      return;
    }
    clipboard.writeText(link).then(
      () => this.copyMessage.set('Enlace copiado.'),
      () => this.copyMessage.set(MANUAL_COPY_MESSAGE),
    );
  }
}
