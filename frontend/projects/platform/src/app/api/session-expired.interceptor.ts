import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthState } from './auth-state';
import { SESSION_PATH } from './platform-api';

/** A 401 on any call ends the session and sends the admin to login. The session calls report their own 401. */
export const sessionExpiredInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthState);
  const router = inject(Router);
  const isSessionCall = req.url === SESSION_PATH && (req.method === 'GET' || req.method === 'POST');

  return next(req).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401 && !isSessionCall) {
        auth.clear();
        void router.navigateByUrl('/ingresar');
      }
      return throwError(() => error);
    }),
  );
};
