import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { routes } from '../app.routes';
import { AuthState } from './auth-state';
import { sessionExpiredInterceptor } from './session-expired.interceptor';

describe('platformGuard', () => {
  let router: Router;
  let http: HttpTestingController;
  let auth: AuthState;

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
  });

  afterEach(() => http.verify());

  it('redirects to the login page when the server has no session', async () => {
    const restored = auth.restore();
    http
      .expectOne('/api/platform/session')
      .flush(null, { status: 401, statusText: 'Unauthorized' });
    await restored;

    await router.navigateByUrl('/organizaciones');

    await vi.waitFor(() => expect(router.url).toBe('/ingresar'));
    expect(auth.isLoggedIn()).toBe(false);
  });

  it('lets the admin reach organizations when the server has a session', async () => {
    const restored = auth.restore();
    http.expectOne('/api/platform/session').flush({ email: 'admin@relay.test' });
    await restored;

    await router.navigateByUrl('/organizaciones');

    expect(router.url).toBe('/organizaciones');
    expect(auth.email()).toBe('admin@relay.test');
  });
});
