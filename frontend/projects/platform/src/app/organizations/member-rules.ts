import { ValidationErrors, ValidatorFn, Validators } from '@angular/forms';
import { MemberStatus, Role } from '../api/models';

export const PASSWORD_MIN_LENGTH = 10;
export const PASSWORD_MAX_LENGTH = 64;

export const ROLE_LABELS: Readonly<Record<Role, string>> = {
  OWNER: 'Propietario',
  ADMIN: 'Admin',
  AGENT: 'Ejecutivo',
};

export const STATUS_LABELS: Readonly<Record<MemberStatus, string>> = {
  ACTIVE: 'Activo',
  DISABLED: 'Desactivado',
};

/** Roles offered when adding someone; the owner role only while the organization has no owner. */
export function assignableRoles(ownerAllowed: boolean): Role[] {
  return ownerAllowed ? ['OWNER', 'ADMIN', 'AGENT'] : ['ADMIN', 'AGENT'];
}

/** Temporary passwords: required in some forms, always 10 to 64 characters when written. */
export function passwordValidators(required: boolean): ValidatorFn[] {
  const length = [
    Validators.minLength(PASSWORD_MIN_LENGTH),
    Validators.maxLength(PASSWORD_MAX_LENGTH),
  ];
  return required ? [Validators.required, ...length] : length;
}

export function passwordErrorMessage(errors: ValidationErrors): string {
  if (errors['required']) {
    return 'Escribe una contraseña temporal.';
  }
  return `Usa entre ${PASSWORD_MIN_LENGTH} y ${PASSWORD_MAX_LENGTH} caracteres.`;
}

export function emailErrorMessage(errors: ValidationErrors): string {
  return errors['required']
    ? 'Escribe el correo electrónico.'
    : 'Revisa el formato del correo electrónico.';
}

/** Up to two letters for an avatar: the first letters of the first two words ("Ana Pérez" → "AP"). */
export function initialsOf(name: string): string {
  const words = name
    .trim()
    .split(/\s+/)
    .filter((word) => word.length > 0);
  const letters = words.slice(0, 2).map((word) => Array.from(word)[0] ?? '');
  return letters.join('').toLocaleUpperCase('es') || '?';
}
