import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { OrganizationSummary } from '../api/models';
import { OrganizationForm } from './organization-form';

const ENDPOINT = { method: 'POST', url: '/api/platform/organizations' };
const LINK = 'https://plataforma.relay.test/invitacion#t=abc123';
const ORGANIZATION: OrganizationSummary = {
  id: 'org-1',
  name: 'Tienda',
  slug: 'tienda',
  status: 'ACTIVE',
  createdAt: '2026-10-01T10:00:00Z',
};

describe('OrganizationForm', () => {
  let fixture: ComponentFixture<OrganizationForm>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [OrganizationForm],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    fixture = TestBed.createComponent(OrganizationForm);
    http = TestBed.inject(HttpTestingController);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    Reflect.deleteProperty(navigator, 'clipboard');
  });

  function typeInto(selector: string, value: string): void {
    const input = element.querySelector<HTMLInputElement>(selector);
    if (!input) {
      throw new Error(`Missing ${selector}`);
    }
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function valueOf(selector: string): string {
    return element.querySelector<HTMLInputElement>(selector)?.value ?? '';
  }

  /** The temporary password field appears only with the temporary-password choice. */
  function choosePassword(): void {
    const radio = element.querySelector<HTMLInputElement>('#org-owner-access-password');
    if (!radio) {
      throw new Error('Missing the temporary password choice');
    }
    radio.checked = true;
    radio.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  function fillValidForm(): void {
    typeInto('#org-name', 'Tienda');
    typeInto('#org-owner-name', 'Ana Pérez');
    typeInto('#org-owner-email', 'ana@tienda.test');
  }

  function submitForm(): void {
    element.querySelector<HTMLButtonElement>('button[type="submit"]')?.click();
    fixture.detectChanges();
  }

  it('hides the temporary password until that choice is made', () => {
    expect(element.querySelector('#org-owner-password')).toBeNull();
    expect(element.querySelector<HTMLInputElement>('#org-owner-access-invite')?.checked).toBe(true);

    choosePassword();
    expect(element.querySelector('#org-owner-password')).not.toBeNull();

    element.querySelector<HTMLInputElement>('#org-owner-access-invite')?.click();
    fixture.detectChanges();
    expect(element.querySelector('#org-owner-password')).toBeNull();
  });

  it('suggests the identifier from the name until the admin edits it', () => {
    typeInto('#org-name', 'Café Norte');
    expect(valueOf('#org-slug')).toBe('cafe-norte');

    typeInto('#org-slug', 'mi-tienda');
    typeInto('#org-name', 'Otro nombre');
    expect(valueOf('#org-slug')).toBe('mi-tienda');
  });

  it('shows the 409 detail under the identifier', async () => {
    fillValidForm();
    submitForm();

    http
      .expectOne(ENDPOINT)
      .flush(
        { detail: 'Ya existe una organización con ese identificador.' },
        { status: 409, statusText: 'Conflict' },
      );
    fixture.detectChanges();
    await fixture.whenStable();

    expect(element.querySelector('#org-slug-error')?.textContent).toContain(
      'Ya existe una organización con ese identificador.',
    );
  });

  it('does not send the owner password when the field is empty', () => {
    fillValidForm();
    submitForm();

    const request = http.expectOne(ENDPOINT);
    expect(request.request.body).toStrictEqual({
      name: 'Tienda',
      slug: 'tienda',
      owner: { name: 'Ana Pérez', email: 'ana@tienda.test' },
    });
    request.flush({ organization: ORGANIZATION, ownerExistingUser: false, invitationLink: LINK });
  });

  it('sends the owner password when one is written', () => {
    fillValidForm();
    choosePassword();
    typeInto('#org-owner-password', 'clave-temporal-1');
    submitForm();

    const request = http.expectOne(ENDPOINT);
    expect(request.request.body).toStrictEqual({
      name: 'Tienda',
      slug: 'tienda',
      owner: { name: 'Ana Pérez', email: 'ana@tienda.test', password: 'clave-temporal-1' },
    });
    request.flush({ organization: ORGANIZATION, ownerExistingUser: false, invitationLink: null });
  });

  it('does not call the server while the owner password is shorter than 10 characters', () => {
    fillValidForm();
    choosePassword();
    typeInto('#org-owner-password', 'corta');
    submitForm();

    http.expectNone(ENDPOINT);
    expect(element.querySelector('#org-owner-password-error')?.textContent).toContain(
      'Usa entre 10 y 64 caracteres.',
    );
  });

  it('shows the owner.* server errors under their fields', async () => {
    fillValidForm();
    choosePassword();
    typeInto('#org-owner-password', 'clave-temporal-1');
    submitForm();

    http.expectOne(ENDPOINT).flush(
      {
        title: 'Datos no válidos',
        errors: {
          'owner.email': 'Revisa el correo electrónico del propietario.',
          'owner.password': 'Usa entre 10 y 64 caracteres.',
        },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();
    await fixture.whenStable();

    expect(element.querySelector('#org-owner-email-error')?.textContent).toContain(
      'Revisa el correo electrónico del propietario.',
    );
    expect(element.querySelector('#org-owner-password-error')?.textContent).toContain(
      'Usa entre 10 y 64 caracteres.',
    );
    expect(element.querySelector('#org-owner-email')?.getAttribute('aria-describedby')).toContain(
      'org-owner-email-error',
    );
  });

  it('shows the invitation link after creating and copies it', async () => {
    const writeText = vi.fn(() => Promise.resolve());
    Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText } });

    fillValidForm();
    submitForm();
    http
      .expectOne(ENDPOINT)
      .flush({ organization: ORGANIZATION, ownerExistingUser: false, invitationLink: LINK });
    fixture.detectChanges();

    expect(valueOf('#org-owner-invitation')).toBe(LINK);
    expect(element.querySelector<HTMLInputElement>('#org-owner-invitation')?.readOnly).toBe(true);
    expect(element.textContent).toContain('Envíale este enlace al propietario; vence en 7 días.');

    element.querySelector<HTMLButtonElement>('rl-invitation-link button')?.click();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelector('rl-invitation-link button')?.textContent).toContain('Copiado');
    });
    expect(writeText).toHaveBeenCalledWith(LINK);
  });

  it('explains that an existing account became the owner, without a link', () => {
    fillValidForm();
    submitForm();
    http.expectOne(ENDPOINT).flush({
      organization: ORGANIZATION,
      ownerExistingUser: true,
      invitationLink: null,
    });
    fixture.detectChanges();

    expect(element.querySelector('#org-owner-invitation')).toBeNull();
    expect(element.textContent).toContain(
      'Esa persona ya tenía cuenta en Relay: quedó como propietaria con su contraseña actual.',
    );
  });
});
