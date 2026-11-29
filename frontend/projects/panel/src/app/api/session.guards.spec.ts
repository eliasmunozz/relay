import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { routes } from '../app.routes';
import { PanelSession, SessionStep } from './models';
import { SessionState } from './session-state';
import { sessionExpiredInterceptor } from './session-expired.interceptor';
import { panelSession } from '../testing/session-fixtures';

describe('session guards', () => {
  let router: Router;
  let http: HttpTestingController;
  let session: SessionState;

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
  });

  afterEach(() => http.verify());

  /** Restores the session the way the app does before its first navigation. */
  async function restore(body: PanelSession | null): Promise<void> {
    const restored = session.restore();
    const request = http.expectOne('/api/panel/session');
    if (body) {
      request.flush(body);
    } else {
      request.flush(null, { status: 401, statusText: 'Unauthorized' });
    }
    await restored;
  }

  async function navigateTo(url: string): Promise<void> {
    await router.navigateByUrl(url);
  }

  it('restores nothing and sends a visitor without session to login', async () => {
    await restore(null);

    expect(session.session()).toBeNull();
    await navigateTo('/bandeja');
    await vi.waitFor(() => expect(router.url).toBe('/ingresar'));
  });

  it('restores the session the server answers with', async () => {
    await restore(panelSession('READY'));

    expect(session.step()).toBe('READY');
    expect(session.current()?.organizationName).toBe('Empresa Norte');
  });

  it.each<[SessionStep, string]>([
    ['CHANGE_PASSWORD', '/cambiar-contrasena'],
    ['CHOOSE_ORGANIZATION', '/organizacion'],
    ['NO_ORGANIZATION', '/organizacion'],
  ])('sends a %s session from the shell to its step page', async (step, path) => {
    await restore(panelSession(step, { organizations: 2 }));

    await navigateTo('/bandeja');

    await vi.waitFor(() => expect(router.url).toBe(path));
  });

  it('lets a READY session into the shell', async () => {
    await restore(panelSession('READY'));

    await navigateTo('/bandeja');

    await vi.waitFor(() => expect(router.url).toBe('/bandeja'));
  });

  it('keeps the password change page for the forced step and for a READY session', async () => {
    await restore(panelSession('CHANGE_PASSWORD'));
    await navigateTo('/cambiar-contrasena');
    await vi.waitFor(() => expect(router.url).toBe('/cambiar-contrasena'));

    session.setSession(panelSession('READY'));
    await navigateTo('/cambiar-contrasena');
    await vi.waitFor(() => expect(router.url).toBe('/cambiar-contrasena'));
  });

  it('sends a session without a password change to the step page from the password page', async () => {
    await restore(panelSession('NO_ORGANIZATION'));

    await navigateTo('/cambiar-contrasena');

    await vi.waitFor(() => expect(router.url).toBe('/organizacion'));
  });

  it('sends a forced password change away from the organization page', async () => {
    await restore(panelSession('CHANGE_PASSWORD'));

    await navigateTo('/organizacion');

    await vi.waitFor(() => expect(router.url).toBe('/cambiar-contrasena'));
  });

  it('keeps the team page for OWNER and ADMIN and sends an AGENT to the settings placeholder', async () => {
    await restore(panelSession('READY', { role: 'ADMIN' }));
    await navigateTo('/ajustes/equipo');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes/equipo'));

    session.setSession(panelSession('READY', { role: 'AGENT' }));
    await navigateTo('/bandeja');
    await navigateTo('/ajustes/equipo');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes'));
  });

  it('keeps the structure and channel pages for OWNER and ADMIN and sends an AGENT to the placeholder', async () => {
    await restore(panelSession('READY', { role: 'ADMIN' }));
    await navigateTo('/ajustes/estructura');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes/estructura'));
    await navigateTo('/ajustes/canales/ch-1');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes/canales/ch-1'));

    session.setSession(panelSession('READY', { role: 'AGENT' }));
    await navigateTo('/ajustes/estructura');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes'));
    await navigateTo('/ajustes/canales/ch-1');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes'));
  });

  it('opens the team page from settings for OWNER and keeps the placeholder for AGENT', async () => {
    await restore(panelSession('READY', { role: 'OWNER' }));
    await navigateTo('/ajustes');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes/equipo'));

    session.setSession(panelSession('READY', { role: 'AGENT' }));
    await navigateTo('/ajustes');
    await vi.waitFor(() => expect(router.url).toBe('/ajustes'));
  });
});
