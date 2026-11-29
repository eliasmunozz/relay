import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { SessionState, pathForStep } from './session-state';
import { canManageSettings } from '../settings/settings-rules';

/** Shell routes: only a READY session gets in. */
export const readyGuard: CanActivateFn = () => {
  const step = inject(SessionState).step();
  return step === 'READY' ? true : inject(Router).createUrlTree([pathForStep(step)]);
};

/** Password change: the forced one (CHANGE_PASSWORD) and the voluntary one (READY). */
export const passwordChangeGuard: CanActivateFn = () => {
  const step = inject(SessionState).step();
  return step === 'CHANGE_PASSWORD' || step === 'READY'
    ? true
    : inject(Router).createUrlTree([pathForStep(step)]);
};

/** Organization choice: after login, and voluntarily from the rail when READY. */
export const organizationGuard: CanActivateFn = () => {
  const step = inject(SessionState).step();
  return step === 'CHOOSE_ORGANIZATION' || step === 'NO_ORGANIZATION' || step === 'READY'
    ? true
    : inject(Router).createUrlTree([pathForStep(step)]);
};

/** /ajustes: OWNER and ADMIN go straight to the team page; AGENT keeps the placeholder. */
export const settingsEntryGuard: CanActivateFn = () => {
  const role = inject(SessionState).role();
  return canManageSettings(role) ? inject(Router).createUrlTree(['/ajustes/equipo']) : true;
};

/** /ajustes/equipo, /ajustes/estructura and /ajustes/canales/:id: only OWNER and ADMIN; others go to the placeholder. */
export const settingsGuard: CanActivateFn = () => {
  const role = inject(SessionState).role();
  return canManageSettings(role) ? true : inject(Router).createUrlTree(['/ajustes']);
};
