import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { SessionState } from '../api/session-state';
import { SessionStep } from '../api/models';
import { panelSession } from '../testing/session-fixtures';
import { ChangePasswordPage } from './change-password-page';

describe('ChangePasswordPage', () => {
  let fixture: ComponentFixture<ChangePasswordPage>;
  let http: HttpTestingController;
  let router: Router;
  let element: HTMLElement;

  function setUp(step: SessionStep): void {
    TestBed.configureTestingModule({
      imports: [ChangePasswordPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    TestBed.inject(SessionState).setSession(panelSession(step));
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ChangePasswordPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  }

  afterEach(() => http.verify());

  function typeInto(selector: string, value: string): void {
    const input = element.querySelector<HTMLInputElement>(selector);
    if (!input) {
      throw new Error(`Missing ${selector}`);
    }
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    fixture.detectChanges();
  }

  function submit(): void {
    element.querySelector<HTMLButtonElement>('button[type="submit"]')?.click();
    fixture.detectChanges();
  }

  describe('when the password is temporary', () => {
    beforeEach(() => setUp('CHANGE_PASSWORD'));

    it('asks only for the new password and its confirmation', () => {
      expect(element.querySelector('#current-password')).toBeNull();
      expect(element.querySelector('#new-password')).not.toBeNull();
      expect(element.querySelector('#confirm-password')).not.toBeNull();
    });

    it('shows the mismatch message and does not call the server', () => {
      typeInto('#new-password', 'nueva-contrasena-1');
      typeInto('#confirm-password', 'otra-contrasena-2');
      submit();

      http.expectNone('/api/panel/me/password');
      expect(element.querySelector('#confirm-password-error')?.textContent).toContain(
        'Las contraseñas no coinciden.',
      );
    });

    it('sends only the new password and goes to the bandeja once the session is READY', async () => {
      typeInto('#new-password', 'nueva-contrasena-1');
      typeInto('#confirm-password', 'nueva-contrasena-1');
      submit();

      const request = http.expectOne({ method: 'PUT', url: '/api/panel/me/password' });
      expect(request.request.body).toEqual({ newPassword: 'nueva-contrasena-1' });
      request.flush(panelSession('READY'));
      await fixture.whenStable();

      expect(router.navigateByUrl).toHaveBeenCalledWith('/bandeja');
    });
  });

  describe('when changing the password voluntarily', () => {
    beforeEach(() => setUp('READY'));

    it('asks for the current password too', () => {
      expect(element.querySelector('#current-password')).not.toBeNull();
    });

    it('sends the current and the new password', () => {
      typeInto('#current-password', 'actual-contrasena');
      typeInto('#new-password', 'nueva-contrasena-1');
      typeInto('#confirm-password', 'nueva-contrasena-1');
      submit();

      const request = http.expectOne({ method: 'PUT', url: '/api/panel/me/password' });
      expect(request.request.body).toEqual({
        currentPassword: 'actual-contrasena',
        newPassword: 'nueva-contrasena-1',
      });
    });

    it('shows the server field error next to the current password', async () => {
      typeInto('#current-password', 'incorrecta-contrasena');
      typeInto('#new-password', 'nueva-contrasena-1');
      typeInto('#confirm-password', 'nueva-contrasena-1');
      submit();

      http
        .expectOne({ method: 'PUT', url: '/api/panel/me/password' })
        .flush(
          { errors: { currentPassword: 'La contraseña actual no es correcta.' } },
          { status: 400, statusText: 'Bad Request' },
        );
      fixture.detectChanges();
      await fixture.whenStable();

      expect(element.querySelector('#current-password-error')?.textContent).toContain(
        'La contraseña actual no es correcta.',
      );
    });
  });
});
