import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthState } from './auth-state';

export const platformGuard: CanActivateFn = () => {
  const router = inject(Router);
  return inject(AuthState).isLoggedIn() ? true : router.createUrlTree(['/ingresar']);
};
