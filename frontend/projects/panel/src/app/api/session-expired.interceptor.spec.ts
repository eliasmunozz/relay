import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { routes } from '../app.routes';
import { PanelApi } from './panel-api';
import { SessionState } from './session-state';
import { sessionExpiredInterceptor } from './session-expired.interceptor';
import { panelSession } from '../testing/session-fixtures';

describe('sessionExpiredInterceptor', () => {
  let router: Router;
  let http: HttpTestingController;
  let session: SessionState;
  let api: PanelApi;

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
    session = TestBed.inject(SessionState);
    api = TestBed.inject(PanelApi);
    session.setSession(panelSession('READY'));
  });

  afterEach(() => http.verify());

  it('clears the session and goes to login when a panel call answers 401', async () => {
    api.listMembers().subscribe({ error: () => undefined });
    http.expectOne('/api/panel/members').flush(null, { status: 401, statusText: 'Unauthorized' });

    await vi.waitFor(() => expect(router.url).toBe('/ingresar'));
    expect(session.session()).toBeNull();
  });

  it('keeps the page when a public call answers 401, as the wrong password of an invitation', async () => {
    api.acceptInvitation({ token: 'abc', password: 'incorrecta' }).subscribe({
      error: () => undefined,
    });
    http
      .expectOne({ method: 'POST', url: '/api/panel/invitations/accept' })
      .flush(null, { status: 401, statusText: 'Unauthorized' });

    expect(session.step()).toBe('READY');
    expect(router.url).not.toBe('/ingresar');
  });

  it('ignores 401 from the session calls, which report their own answer', async () => {
    api.login({ email: 'ana@relay.test', password: 'incorrecta' }).subscribe({
      error: () => undefined,
    });
    http
      .expectOne({ method: 'POST', url: '/api/panel/session' })
      .flush(null, { status: 401, statusText: 'Unauthorized' });

    expect(session.step()).toBe('READY');
  });
});
