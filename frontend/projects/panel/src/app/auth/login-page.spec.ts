import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { SessionState } from '../api/session-state';
import { SessionStep } from '../api/models';
import { panelSession } from '../testing/session-fixtures';
import { LoginPage } from './login-page';

describe('LoginPage', () => {
  let fixture: ComponentFixture<LoginPage>;
  let http: HttpTestingController;
  let router: Router;
  let session: SessionState;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [LoginPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    http = TestBed.inject(HttpTestingController);
    session = TestBed.inject(SessionState);
    fixture = TestBed.createComponent(LoginPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  function fillAndSubmit(email: string, password: string): void {
    typeInto('#login-email', email);
    typeInto('#login-password', password);
    element.querySelector<HTMLButtonElement>('button[type="submit"]')?.click();
    fixture.detectChanges();
  }

  function typeInto(selector: string, value: string): void {
    const input = element.querySelector<HTMLInputElement>(selector);
    if (!input) {
      throw new Error(`Missing ${selector}`);
    }
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it.each<[SessionStep, string]>([
    ['READY', '/bandeja'],
    ['CHOOSE_ORGANIZATION', '/organizacion'],
    ['NO_ORGANIZATION', '/organizacion'],
    ['CHANGE_PASSWORD', '/cambiar-contrasena'],
  ])('stores the %s session and goes to %s after login', async (step, path) => {
    fillAndSubmit('ana@relay.test', 'secreto-largo');

    http
      .expectOne({ method: 'POST', url: '/api/panel/session' })
      .flush(panelSession(step, { organizations: 2 }));
    await fixture.whenStable();

    expect(session.step()).toBe(step);
    expect(router.navigateByUrl).toHaveBeenCalledWith(path);
  });

  it('shows the same message as wrong data when the server answers 401', async () => {
    fillAndSubmit('ana@relay.test', 'incorrecta');

    http
      .expectOne({ method: 'POST', url: '/api/panel/session' })
      .flush(null, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();
    await fixture.whenStable();

    expect(element.querySelector('#login-error')?.textContent).toContain(
      'Correo o contraseña incorrectos.',
    );
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('shows the rate limit message when the server answers 429', async () => {
    fillAndSubmit('ana@relay.test', 'secreto-largo');

    http
      .expectOne({ method: 'POST', url: '/api/panel/session' })
      .flush(null, { status: 429, statusText: 'Too Many Requests' });
    fixture.detectChanges();
    await fixture.whenStable();

    expect(element.querySelector('#login-error')?.textContent).toContain(
      'Demasiados intentos. Espera un minuto y vuelve a intentarlo.',
    );
  });

  it('does not call the server while a field is blank', () => {
    fillAndSubmit('', 'secreto');

    http.expectNone('/api/panel/session');
    expect(element.querySelector('#login-email-error')?.textContent).toContain(
      'Escribe tu correo electrónico.',
    );
  });
});
