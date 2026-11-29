import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { SessionState, pathForStep } from './session-state';
import { SESSION_PATH } from './panel-api';

const PANEL_PREFIX = '/api/panel/';

/**
 * Calls where a 401 is an answer, not an expired session: login and session restore,
 * the public recovery and invitation calls (the invitation accept answers 401 for a wrong password).
 */
const CALLS_THAT_REPORT_401 = new Set<string>([
  `GET ${SESSION_PATH}`,
  `POST ${SESSION_PATH}`,
  'POST /api/panel/password-reset',
  'POST /api/panel/password-reset/confirm',
  'POST /api/panel/invitations/lookup',
  'POST /api/panel/invitations/accept',
]);

/**
 * A 401 on any other panel call ends the session and sends the user to login. A 403 may mean the membership ended
 * (disabled member, suspended organization): the session is read again and, if it is no longer READY, the user goes
 * to the step it is in.
 */
export const sessionExpiredInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(PANEL_PREFIX)) {
    return next(req);
  }
  const session = inject(SessionState);
  const router = inject(Router);
  const reportsOwn401 = CALLS_THAT_REPORT_401.has(`${req.method} ${req.url}`);

  return next(req).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401 && !reportsOwn401) {
        session.clear();
        void router.navigateByUrl('/ingresar');
      }
      if (error instanceof HttpErrorResponse && error.status === 403 && !reportsOwn401) {
        void session.restore().then(() => {
          if (session.step() !== 'READY') {
            void router.navigateByUrl(pathForStep(session.step()));
          }
        });
      }
      return throwError(() => error);
    }),
  );
};
