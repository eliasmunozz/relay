import { Role } from '../api/models';

/** Settings pages (equipo, estructura, canales) are for OWNER and ADMIN; AGENT keeps the placeholder. */
export function canManageSettings(role: Role | null): boolean {
  return role === 'OWNER' || role === 'ADMIN';
}
