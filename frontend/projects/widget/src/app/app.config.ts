import {
  ApplicationConfig,
  provideBrowserGlobalErrorListeners,
  provideZonelessChangeDetection,
} from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { visitorTokenInterceptor } from './api/visitor-token.interceptor';
import { RealtimeService, StompRealtimeService } from './realtime/realtime.service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideZonelessChangeDetection(),
    provideHttpClient(withInterceptors([visitorTokenInterceptor])),
    { provide: RealtimeService, useClass: StompRealtimeService },
  ],
};
