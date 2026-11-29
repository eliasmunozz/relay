import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { LoginPage } from './login-page';

describe('LoginPage', () => {
  let fixture: ComponentFixture<LoginPage>;
  let http: HttpTestingController;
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
    fixture = TestBed.createComponent(LoginPage);
    http = TestBed.inject(HttpTestingController);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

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

  it('shows the wrong credentials message when the server answers 401', async () => {
    fillAndSubmit('ana@relay.test', 'incorrecta');

    http
      .expectOne({ method: 'POST', url: '/api/platform/session' })
      .flush(null, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();
    await fixture.whenStable();

    expect(element.querySelector('#login-error')?.textContent).toContain(
      'Correo o contraseña incorrectos.',
    );
  });

  it('shows the connection message for any other failure', async () => {
    fillAndSubmit('ana@relay.test', 'secreto');

    http
      .expectOne({ method: 'POST', url: '/api/platform/session' })
      .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown Error' });
    fixture.detectChanges();
    await fixture.whenStable();

    expect(element.querySelector('#login-error')?.textContent).toContain(
      'No pudimos conectar. Inténtalo de nuevo.',
    );
  });

  it('does not call the server while a field is blank', () => {
    fillAndSubmit('', 'secreto');

    http.expectNone('/api/platform/session');
    expect(element.querySelector('#login-email-error')?.textContent).toContain(
      'Escribe tu correo electrónico.',
    );
  });
});
