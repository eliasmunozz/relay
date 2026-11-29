import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { routes } from '../app.routes';
import { AuthState } from './auth-state';
import { PlatformApi } from './platform-api';
import { sessionExpiredInterceptor } from './session-expired.interceptor';

describe('sessionExpiredInterceptor', () => {
  let router: Router;
  let http: HttpTestingController;
  let auth: AuthState;
  let api: PlatformApi;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    router = TestBed.inject(Router);
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthState);
    api = TestBed.inject(PlatformApi);
  });

  afterEach(() => http.verify());

  it('clears the session and goes to login when any other call returns 401', async () => {
    auth.setSession('admin@relay.test');

    api.listOrganizations().subscribe({ error: () => undefined });
    http
      .expectOne('/api/platform/organizations')
      .flush(null, { status: 401, statusText: 'Unauthorized' });

    await vi.waitFor(() => expect(router.url).toBe('/ingresar'));
    expect(auth.isLoggedIn()).toBe(false);
  });
});
