import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { AssistantSettings, StructureView } from '../api/models';
import { norteChannel, norteCompany, oneCompanyStructure } from '../testing/structure-fixtures';
import { AssistantPage } from './assistant-page';

const SITE_URL = '/api/panel/sites/site-norte/assistant';
const TEST_URL = `${SITE_URL}/test`;
const CHANNEL_URL = '/api/panel/channels/ch-1';

const SETTINGS: AssistantSettings = {
  siteId: 'site-norte',
  enabled: false,
  name: 'relAI',
  instructions: '',
  knowledge: '',
  teamIds: [],
  mode: 'NO_AGENTS',
  maxReplies: 8,
  aiAvailable: true,
  aiReason: null,
};

describe('AssistantPage', () => {
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [AssistantPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  /** Opens the page and answers its requests: the structure, the assistant and the web chat. */
  function render(
    settings: AssistantSettings = SETTINGS,
    structure: StructureView = oneCompanyStructure(),
  ): ComponentFixture<AssistantPage> {
    const fixture = TestBed.createComponent(AssistantPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/panel/structure').flush(structure);
    http.expectOne(SITE_URL).flush(settings);
    http.expectOne(CHANNEL_URL).flush(norteChannel({ teamIds: ['t-ventas', 't-soporte'] }));
    fixture.detectChanges();
    return fixture;
  }

  function control(id: string): HTMLInputElement | HTMLTextAreaElement {
    const found = element.querySelector<HTMLInputElement | HTMLTextAreaElement>(`#${id}`);
    if (!found) {
      throw new Error(`Missing #${id}`);
    }
    return found;
  }

  function setValue(id: string, value: string): void {
    const field = control(id);
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  function clickControl(selector: string): void {
    const target = element.querySelector<HTMLElement>(selector);
    if (!target) {
      throw new Error(`Missing ${selector}`);
    }
    target.click();
  }

  function buttonNamed(text: string): HTMLButtonElement {
    const button = Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find(
      (item) => item.textContent?.trim() === text,
    );
    if (!button) {
      throw new Error(`Missing button ${text}`);
    }
    return button;
  }

  function submit(fixture: ComponentFixture<AssistantPage>): void {
    element.querySelector('form')?.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  }

  function areaInput(name: string): HTMLElement {
    const label = Array.from(
      element.querySelectorAll<HTMLLabelElement>('#assistant-areas label'),
    ).find((item) => item.textContent?.trim() === name);
    const input = label?.querySelector<HTMLElement>('input');
    if (!input) {
      throw new Error(`Missing area ${name}`);
    }
    return input;
  }

  it('shows the settings of the site with a web chat, and its areas', () => {
    render();

    const options = Array.from(
      element.querySelectorAll<HTMLOptionElement>('#assistant-site option'),
      (option) => option.textContent?.trim(),
    );
    expect(options).toEqual(['Tienda Norte']);
    expect((control('assistant-name') as HTMLInputElement).value).toBe('relAI');
    expect(
      Array.from(element.querySelectorAll('#assistant-areas label'), (label) =>
        label.textContent?.trim(),
      ),
    ).toEqual(['Ventas', 'Soporte']);
    expect(element.querySelector('rl-alert[data-tone="warning"]')).toBeNull();
  });

  it('asks for a web chat first when no site has one', () => {
    const fixture = TestBed.createComponent(AssistantPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/panel/structure').flush({
      companies: [
        {
          ...norteCompany(),
          sites: [{ id: 'site-outlet', name: 'Outlet Norte', url: null, channel: null }],
        },
      ],
    });
    fixture.detectChanges();

    expect(element.textContent).toContain('Primero crea el chat web de un sitio.');
    expect(element.querySelector('#assistant-site')).toBeNull();
    expect(element.querySelector('a[href="/ajustes/estructura"]')).not.toBeNull();
  });

  it('says why the assistant cannot answer and keeps the team on the chats', () => {
    render({ ...SETTINGS, aiAvailable: false, aiReason: 'LIMIT_REACHED' });

    const band = element.querySelector('rl-alert[data-tone="warning"]');
    expect(band?.textContent).toContain('Tu organización llegó a su tope mensual de IA.');
    expect(band?.textContent).toContain(
      'Mientras tanto, las conversaciones las atiende tu equipo.',
    );
  });

  it('saves the form as the request body', () => {
    const fixture = render();

    clickControl('#assistant-enabled');
    setValue('assistant-name', 'Sofía');
    clickControl('#assistant-mode-OUTSIDE_HOURS');
    areaInput('Soporte').click();
    setValue('assistant-instructions', '  Sé breve.  ');
    setValue('assistant-knowledge', 'Envíos en 48 horas.');
    setValue('assistant-max-replies', '5');
    submit(fixture);

    const request = http.expectOne({ method: 'PUT', url: SITE_URL });
    expect(request.request.body).toEqual({
      enabled: true,
      name: 'Sofía',
      instructions: 'Sé breve.',
      knowledge: 'Envíos en 48 horas.',
      teamIds: ['t-soporte'],
      mode: 'OUTSIDE_HOURS',
      maxReplies: 5,
    });
    request.flush({
      ...SETTINGS,
      enabled: true,
      name: 'Sofía',
      instructions: 'Sé breve.',
      knowledge: 'Envíos en 48 horas.',
      teamIds: ['t-soporte'],
      mode: 'OUTSIDE_HOURS',
      maxReplies: 5,
    });
    fixture.detectChanges();

    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Cambios guardados.',
    );
  });

  it('shows the server field error next to its field', () => {
    const fixture = render();

    submit(fixture);
    http
      .expectOne({ method: 'PUT', url: SITE_URL })
      .flush(
        { errors: { teamIds: 'Elige áreas de este sitio.' } },
        { status: 400, statusText: 'Bad Request' },
      );
    fixture.detectChanges();

    expect(element.querySelector('#assistant-areas-error')?.textContent).toContain(
      'Elige áreas de este sitio.',
    );
  });

  it('shows the reply of the test as plain text', () => {
    const fixture = render();

    setValue('assistant-test-text', 'Hola');
    buttonNamed('Enviar').click();
    const request = http.expectOne({ method: 'POST', url: TEST_URL });
    expect(request.request.body).toEqual({
      name: 'relAI',
      instructions: '',
      knowledge: '',
      messages: [{ role: 'CONTACT', text: 'Hola' }],
    });
    request.flush({ reply: '<b>x</b>', handoff: null });
    fixture.detectChanges();

    const transcript = element.querySelector('.transcript') as HTMLElement;
    expect(transcript.textContent).toContain('Hola');
    expect(transcript.textContent).toContain('<b>x</b>');
    expect(transcript.querySelector('b')).toBeNull();
  });

  it('shows the hand-off and stops the test until it is restarted', () => {
    const fixture = render();

    setValue('assistant-test-text', 'Quiero devolver mi compra');
    buttonNamed('Enviar').click();
    http.expectOne({ method: 'POST', url: TEST_URL }).flush({
      reply: null,
      handoff: { reason: 'Pide una devolución', summary: 'Compra del 3 de octubre' },
    });
    fixture.detectChanges();

    expect(element.querySelector('.system')?.textContent).toContain(
      'Derivaría a tu equipo: Pide una devolución Resumen: Compra del 3 de octubre',
    );
    expect((control('assistant-test-text') as HTMLTextAreaElement).disabled).toBe(true);
    expect(buttonNamed('Enviar').disabled).toBe(true);

    buttonNamed('Reiniciar prueba').click();
    fixture.detectChanges();

    expect(element.querySelector('.system')).toBeNull();
    expect((control('assistant-test-text') as HTMLTextAreaElement).disabled).toBe(false);
  });

  it('shows why the test could not run', () => {
    const fixture = render();

    setValue('assistant-test-text', 'Hola');
    buttonNamed('Enviar').click();
    http
      .expectOne({ method: 'POST', url: TEST_URL })
      .flush(
        { detail: 'La IA no está activada para tu organización. Pídela al equipo de Relay.' },
        { status: 409, statusText: 'Conflict' },
      );
    fixture.detectChanges();

    expect(element.querySelector('rl-alert[data-tone="danger"]')?.textContent).toContain(
      'La IA no está activada para tu organización.',
    );
  });
});
