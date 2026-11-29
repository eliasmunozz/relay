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
import { finalize } from 'rxjs';
import { RlAlert, RlButton, RlControl, RlDialog, RlField } from '@relay/shared';
import { InsightCategory, InsightCategoryInput } from '../api/models';
import { PanelApi } from '../api/panel-api';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';

export const CATEGORY_NAME_MAX_LENGTH = 60;
export const CATEGORY_DESCRIPTION_MAX_LENGTH = 300;
const SAVE_ERROR_MESSAGE = 'No pudimos guardar. Inténtalo de nuevo.';

type Field = 'name' | 'description';

/** Creates a category, or edits its name and description. The parent provides the one to edit. */
@Component({
  selector: 'rl-category-dialog',
  imports: [ReactiveFormsModule, RlAlert, RlButton, RlControl, RlDialog, RlField],
  templateUrl: './category-dialog.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryDialog implements OnInit {
  /** Null to create a category. */
  readonly category = input<InsightCategory | null>(null);
  readonly saved = output<InsightCategory>();
  readonly closed = output<void>();

  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(CATEGORY_NAME_MAX_LENGTH),
      ],
    }),
    description: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(CATEGORY_DESCRIPTION_MAX_LENGTH)],
    }),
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
    const category = this.category();
    this.form.setValue({
      name: category?.name ?? '',
      description: category?.description ?? '',
    });
  }

  protected title(): string {
    return this.category() ? 'Editar categoría' : 'Nueva categoría';
  }

  protected submitLabel(): string {
    return this.category() ? 'Guardar' : 'Crear';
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
    if (field === 'description') {
      return `Usa como máximo ${CATEGORY_DESCRIPTION_MAX_LENGTH} caracteres.`;
    }
    return control.hasError('maxlength')
      ? `Usa como máximo ${CATEGORY_NAME_MAX_LENGTH} caracteres.`
      : 'Escribe el nombre.';
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.submitting()) {
      return;
    }

    const { name, description } = this.form.getRawValue();
    const text = description.trim();
    const body: InsightCategoryInput = {
      name: name.trim(),
      description: text === '' ? null : text,
    };
    const category = this.category();
    const request = category
      ? this.api.updateInsightCategory(category.id, body)
      : this.api.createInsightCategory(body);

    this.formError.set(null);
    this.submitting.set(true);
    request
      .pipe(
        finalize(() => this.submitting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (saved) => this.saved.emit(saved),
        error: (error: unknown) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400) {
      const errors = fieldErrorsOf(error, ['name', 'description']);
      if (Object.keys(errors).length > 0) {
        this.serverErrors.set(errors);
        return;
      }
    }
    this.formError.set(problemOf(error).detail ?? SAVE_ERROR_MESSAGE);
  }
}
