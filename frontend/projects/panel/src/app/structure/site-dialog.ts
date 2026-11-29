import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable, finalize } from 'rxjs';
import { SiteInput, SiteView } from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { failureMessage } from '../ui/messages';
import { NAME_MAX_LENGTH } from './name-dialog';

type Field = 'name' | 'url';

const SAVE_ERROR_MESSAGE = 'No pudimos guardar el sitio. Inténtalo de nuevo.';
const URL_MESSAGE = 'Escribe la dirección completa, como https://tienda.cl.';

/** Creates a site, or edits its name and address. The parent provides the request. */
@Component({
  selector: 'rl-site-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './site-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SiteDialog implements OnInit {
  /** Null to create a site. */
  readonly site = input<SiteView | null>(null);
  readonly save = input.required<(site: SiteInput) => Observable<unknown>>();
  readonly saved = output<void>();
  readonly closed = output<void>();

  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(NAME_MAX_LENGTH),
      ],
    }),
    url: new FormControl('', { nonNullable: true }),
  });
  protected readonly submitting = signal(false);
  protected readonly serverErrors = signal<Partial<Record<Field, string>>>({});
  protected readonly formError = signal<string | null>(null);

  constructor() {
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.serverErrors.set({});
    });
  }

  ngOnInit(): void {
    const site = this.site();
    this.form.setValue({ name: site?.name ?? '', url: site?.url ?? '' });
  }

  protected title(): string {
    return this.site() ? 'Editar sitio' : 'Agregar sitio';
  }

  protected fieldError(field: Field): string | null {
    const serverError = this.serverErrors()[field];
    if (serverError) {
      return serverError;
    }
    if (field === 'url') {
      return this.form.controls.url.touched ? this.urlError() : null;
    }
    const control = this.form.controls.name;
    if (!control.touched || control.valid) {
      return null;
    }
    return control.hasError('maxlength')
      ? `Usa como máximo ${NAME_MAX_LENGTH} caracteres.`
      : 'Escribe el nombre.';
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.controls.name.invalid || this.urlError() !== null || this.submitting()) {
      return;
    }

    const { name, url } = this.form.getRawValue();
    const address = url.trim();
    this.formError.set(null);
    this.submitting.set(true);
    this.save()({ name: name.trim(), url: address === '' ? null : address })
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => this.saved.emit(),
        error: (error: unknown) => this.showError(error),
      });
  }

  /** Empty is allowed; anything else must be a full http or https address. */
  private urlError(): string | null {
    const url = this.form.controls.url.value.trim();
    return url === '' || /^https?:\/\/\S+$/i.test(url) ? null : URL_MESSAGE;
  }

  private showError(error: unknown): void {
    const status = statusOf(error);
    if (status === 400) {
      const errors = fieldErrorsOf(error, ['name', 'url']);
      if (Object.keys(errors).length > 0) {
        this.serverErrors.set(errors);
        return;
      }
    }
    if (status === 409) {
      this.serverErrors.set({ name: problemOf(error).detail ?? SAVE_ERROR_MESSAGE });
      return;
    }
    this.formError.set(failureMessage(error, SAVE_ERROR_MESSAGE));
  }
}
