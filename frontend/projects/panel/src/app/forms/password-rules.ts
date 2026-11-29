import { AbstractControl, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';

export const PASSWORD_MIN_LENGTH = 10;
export const PASSWORD_MAX_LENGTH = 64;
export const PASSWORD_HINT = `Usa entre ${PASSWORD_MIN_LENGTH} y ${PASSWORD_MAX_LENGTH} caracteres.`;

/** Mirrors the server rules for a new password. */
export function newPasswordValidators(): ValidatorFn[] {
  return [
    Validators.required,
    Validators.minLength(PASSWORD_MIN_LENGTH),
    Validators.maxLength(PASSWORD_MAX_LENGTH),
  ];
}

export function newPasswordMessage(errors: ValidationErrors): string {
  return errors['required'] ? 'Escribe la contraseña.' : PASSWORD_HINT;
}

/** Group validator: `newPassword` and `confirmPassword` must be equal. */
export const passwordsMatch: ValidatorFn = (group: AbstractControl): ValidationErrors | null => {
  const newPassword = group.get('newPassword')?.value;
  const confirmation = group.get('confirmPassword')?.value;
  return newPassword === confirmation ? null : { mismatch: true };
};

export function confirmationMessage(errors: ValidationErrors): string {
  return errors['required'] ? 'Repite la contraseña.' : 'Las contraseñas no coinciden.';
}
