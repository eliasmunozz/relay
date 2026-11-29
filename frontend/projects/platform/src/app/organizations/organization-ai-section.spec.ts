import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { LOCALE_ID } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import localeEsCl from '@angular/common/locales/es-CL';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { OrganizationAi } from '../api/models';
import { OrganizationAiSection } from './organization-ai-section';

registerLocaleData(localeEsCl);

const URL = '/api/platform/organizations/org-1/ai';
const OFF: OrganizationAi = {
  configured: true,
  enabled: false,
  monthlyTokenLimit: 2000000,
  usedThisMonth: 0,
  available: false,
};

describe('OrganizationAiSection', () => {
  let fixture: ComponentFixture<OrganizationAiSection>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [OrganizationAiSection],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: LOCALE_ID, useValue: 'es-CL' },
      ],
    });
    fixture = TestBed.createComponent(OrganizationAiSection);
    http = TestBed.inject(HttpTestingController);
    element = fixture.nativeElement as HTMLElement;
    fixture.componentRef.setInput('organizationId', 'org-1');
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  function open(ai: OrganizationAi): void {
    http.expectOne(URL).flush(ai);
    fixture.detectChanges();
  }

  function button(label: string): HTMLButtonElement {
    return Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find(
      (item) => item.textContent?.trim() === label,
    )!;
  }

  it('shows the state and the usage of the month', () => {
    open({ ...OFF, enabled: true, available: true, usedThisMonth: 1500000 });

    expect(element.textContent).toContain('Disponible');
    expect(element.textContent).toContain('1.500.000 de 2.000.000 tokens');
    expect(element.querySelector('[role="meter"]')?.getAttribute('aria-valuenow')).toBe('75');
    expect(button('Probar conexión').disabled).toBe(false);
  });

  it('warns when the server has no API key and keeps the test off', () => {
    open({ ...OFF, configured: false });

    expect(element.textContent).toContain('RELAY_AI_API_KEY');
    expect(element.textContent).toContain('Sin clave');
    expect(button('Probar conexión').disabled).toBe(true);
  });

  it('saves the switch and the limit', () => {
    open(OFF);
    const toggle = element.querySelector<HTMLInputElement>('#ai-enabled')!;
    toggle.checked = true;
    toggle.dispatchEvent(new Event('change'));
    const limit = element.querySelector<HTMLInputElement>('#ai-limit')!;
    limit.value = '500.000';
    limit.dispatchEvent(new Event('input'));
    button('Guardar').click();

    const request = http.expectOne({ method: 'PUT', url: URL });
    expect(request.request.body).toEqual({ enabled: true, monthlyTokenLimit: 500000 });
    request.flush({ ...OFF, enabled: true, monthlyTokenLimit: 500000, available: true });
    fixture.detectChanges();

    expect(element.textContent).toContain('IA activada.');
  });

  it('rejects a limit that is not a number before sending it', () => {
    open(OFF);
    const limit = element.querySelector<HTMLInputElement>('#ai-limit')!;
    limit.value = 'mucho';
    limit.dispatchEvent(new Event('input'));
    button('Guardar').click();
    fixture.detectChanges();

    expect(element.textContent).toContain('Usa un número entre 0 y 1.000.000.000.');
  });

  it('shows the server message when the connection test fails', () => {
    open({ ...OFF, enabled: true, available: true });
    button('Probar conexión').click();

    http
      .expectOne({ method: 'POST', url: `${URL}/test` })
      .flush(
        { detail: 'La API de Claude no respondió. Intenta de nuevo en un rato.' },
        { status: 502, statusText: 'Bad Gateway' },
      );
    fixture.detectChanges();

    expect(element.textContent).toContain('La API de Claude no respondió.');
  });
});
