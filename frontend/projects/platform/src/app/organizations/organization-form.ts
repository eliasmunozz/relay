import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { finalize } from 'rxjs';
import { RlAlert, RlButton, RlControl, RlField, RlFold } from '@relay/shared';
import { PlatformApi } from '../api/platform-api';
import { CreatedOrganization, NewOwner, OrganizationSummary } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem-detail';
import { visibleFieldError } from './form-errors';
import { InvitationLink } from './invitation-link';
import { emailErrorMessage, passwordErrorMessage, passwordValidators } from './member-rules';
import {
  NAME_MAX_LENGTH,
  SLUG_MAX_LENGTH,
  SLUG_MIN_LENGTH,
  SLUG_PATTERN,
  suggestSlug,
} from './organization-rules';

type FieldPath = 'name' | 'slug' | 'owner.name' | 'owner.email' | 'owner.password';
type ServerErrors = Partial<Record<FieldPath, string>>;
/** How the owner gets access: an invitation link (default) or a temporary password written by the admin. */
export type OwnerAccess = 'invite' | 'password';

const FIELD_PATHS: readonly FieldPath[] = [
  'name',
  'slug',
  'owner.name',
  'owner.email',
  'owner.password',
];
/** The id of each control; its rl-field help and error take `<id>-help` and `<id>-error`. */
const FIELD_IDS: Readonly<Record<FieldPath, string>> = {
  name: 'org-name',
  slug: 'org-slug',
  'owner.name': 'org-owner-name',
  'owner.email': 'org-owner-email',
  'owner.password': 'org-owner-password',
};
const HELPED: ReadonlySet<FieldPath> = new Set<FieldPath>(['slug', 'owner.password']);
const GENERIC_ERROR = 'No pudimos crear la organización. Inténtalo de nuevo.';
const OWNER_EXISTING_USER =
  'Esa persona ya tenía cuenta en Relay: quedó como propietaria con su contraseña actual.';

@Component({
  selector: 'rl-organization-form',
  imports: [InvitationLink, ReactiveFormsModule, RlAlert, RlButton, RlControl, RlField, RlFold],
  templateUrl: './organization-form.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationForm {
  readonly created = output<OrganizationSummary>();

  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.maxLength(NAME_MAX_LENGTH),
        Validators.pattern(/\S/),
      ],
    }),
    slug: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.minLength(SLUG_MIN_LENGTH),
        Validators.maxLength(SLUG_MAX_LENGTH),
        Validators.pattern(SLUG_PATTERN),
      ],
    }),
    owner: new FormGroup({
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
      password: new FormControl('', { nonNullable: true, validators: passwordValidators(false) }),
    }),
  });
  protected readonly access = signal<OwnerAccess>('invite');
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<ServerErrors>({});
  protected readonly formError = signal<string | null>(null);
  /** What the server answered for the last created organization; shown until dismissed. */
  protected readonly result = signal<CreatedOrganization | null>(null);

  /** Once the user types an identifier, it stops following the name. */
  private slugEdited = false;

  constructor() {
    // Programmatic updates use emitEvent: false, so slug.valueChanges only fires on user input.
    this.form.controls.name.valueChanges.pipe(takeUntilDestroyed()).subscribe((name) => {
      if (!this.slugEdited) {
        this.form.controls.slug.setValue(suggestSlug(name), { emitEvent: false });
        this.serverErrors.update((errors) => ({ ...errors, slug: undefined }));
      }
      this.clearServerError('name');
    });

    this.form.controls.slug.valueChanges.pipe(takeUntilDestroyed()).subscribe((slug) => {
      this.slugEdited = slug.length > 0;
      this.clearServerError('slug');
    });
  }

  protected fieldError(path: FieldPath): string | null {
    return visibleFieldError(this.form.get(path), this.serverErrors()[path], (errors) =>
      this.clientError(path, errors),
    );
  }

  protected describedBy(path: FieldPath): string | null {
    const id = FIELD_IDS[path];
    const ids = HELPED.has(path) ? [`${id}-help`] : [];
    if (this.fieldError(path)) {
      ids.push(`${id}-error`);
    }
    return ids.length > 0 ? ids.join(' ') : null;
  }

  protected fieldId(path: FieldPath): string {
    return FIELD_IDS[path];
  }

  /** Switching to the invitation drops a password written before; the password is required otherwise. */
  protected chooseAccess(access: OwnerAccess): void {
    this.access.set(access);
    const password = this.form.controls.owner.controls.password;
    password.setValidators(passwordValidators(access === 'password'));
    if (access === 'invite') {
      password.setValue('', { emitEvent: false });
      this.clearServerError('owner.password');
    }
    password.updateValueAndValidity({ emitEvent: false });
    password.markAsUntouched();
  }

  protected dismissResult(): void {
    this.result.set(null);
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { name, slug, owner } = this.form.getRawValue();
    this.formError.set(null);
    this.result.set(null);
    this.submitting.set(true);
    this.api
      .createOrganization({ name: name.trim(), slug, owner: ownerBody(owner) })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (created) => {
          this.reset();
          this.result.set(created);
          this.created.emit(created.organization);
        },
        error: (error: unknown) => this.showServerError(error),
      });
  }

  private clientError(path: FieldPath, errors: ValidationErrors): string {
    if (path === 'name') {
      return errors['maxlength']
        ? `El nombre no puede tener más de ${NAME_MAX_LENGTH} caracteres.`
        : 'Escribe un nombre.';
    }
    if (path === 'slug') {
      if (errors['maxlength']) {
        return `El identificador no puede tener más de ${SLUG_MAX_LENGTH} caracteres.`;
      }
      if (errors['minlength']) {
        return `El identificador necesita al menos ${SLUG_MIN_LENGTH} caracteres.`;
      }
      if (errors['pattern']) {
        return 'Usa solo minúsculas, números y guiones, sin empezar ni terminar con guion.';
      }
      return 'Escribe un identificador.';
    }
    if (path === 'owner.name') {
      return errors['maxlength']
        ? `El nombre no puede tener más de ${NAME_MAX_LENGTH} caracteres.`
        : 'Escribe el nombre del propietario.';
    }
    if (path === 'owner.email') {
      return emailErrorMessage(errors);
    }
    return passwordErrorMessage(errors);
  }

  private showServerError(error: unknown): void {
    const status = statusOf(error);
    const problem = problemOf(error);

    if (status === 409) {
      this.serverErrors.set({
        slug: problem.detail ?? 'Ya existe una organización con ese identificador.',
      });
      return;
    }
    if (status === 400) {
      const mapped = fieldErrorsOf(problem, FIELD_PATHS);
      if (Object.keys(mapped).length > 0) {
        this.serverErrors.set(mapped);
        return;
      }
      this.formError.set('Revisa los datos e inténtalo de nuevo.');
      return;
    }
    this.formError.set(GENERIC_ERROR);
  }

  private clearServerError(path: FieldPath): void {
    this.serverErrors.update((errors) => ({ ...errors, [path]: undefined }));
  }

  private reset(): void {
    this.form.reset(
      { name: '', slug: '', owner: { name: '', email: '', password: '' } },
      { emitEvent: false },
    );
    this.chooseAccess('invite');
    this.slugEdited = false;
    this.serverErrors.set({});
    this.formError.set(null);
  }
}

/** The password is left out of the body when it is empty: the server then sends an invitation. */
function ownerBody(owner: { name: string; email: string; password: string }): NewOwner {
  const body = { name: owner.name.trim(), email: owner.email.trim() };
  return owner.password ? { ...body, password: owner.password } : body;
}
