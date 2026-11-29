import { registerLocaleData } from '@angular/common';
import localeEsCl from '@angular/common/locales/es-CL';
import { provideHttpClient, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import {
  ApplicationConfig,
  LOCALE_ID,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
  provideZonelessChangeDetection,
} from '@angular/core';
import { provideRouter, withComponentInputBinding, withViewTransitions } from '@angular/router';
import { sessionExpiredInterceptor } from './api/session-expired.interceptor';
import { SessionState } from './api/session-state';
import { routes } from './app.routes';

registerLocaleData(localeEsCl);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideZonelessChangeDetection(),
    { provide: LOCALE_ID, useValue: 'es-CL' },
    provideRouter(routes, withComponentInputBinding(), withViewTransitions()),
    // Reads the server session before the first navigation; the call also sets the XSRF-TOKEN cookie.
    provideAppInitializer(() => inject(SessionState).restore()),
    provideHttpClient(withXsrfConfiguration({}), withInterceptors([sessionExpiredInterceptor])),
  ],
};
