import { MemberStatus, Role } from '../api/models';

export const ROLE_LABELS: Readonly<Record<Role, string>> = {
  OWNER: 'Propietario',
  ADMIN: 'Admin',
  AGENT: 'Ejecutivo',
};

export const STATUS_LABELS: Readonly<Record<MemberStatus, string>> = {
  ACTIVE: 'Activo',
  DISABLED: 'Desactivado',
};

export function roleLabel(role: Role): string {
  return ROLE_LABELS[role];
}
