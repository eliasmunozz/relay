import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { norteChannel, oneCompanyStructure } from '../testing/structure-fixtures';
import { ChannelPage } from './channel-page';

describe('ChannelPage', () => {
  let fixture: ComponentFixture<ChannelPage>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ChannelPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ChannelPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.componentRef.setInput('id', 'ch-1');
    fixture.detectChanges();
    http.expectOne('/api/panel/channels/ch-1').flush(norteChannel());
    http.expectOne('/api/panel/structure').flush(oneCompanyStructure());
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  function field<T extends HTMLElement>(selector: string): T {
    const node = element.querySelector<T>(selector);
    if (!node) {
      throw new Error(`Missing ${selector}`);
    }
    return node;
  }

  /** The save button sits in the page's action bar, linked to the form by its id. */
  function button(text: string): HTMLButtonElement {
    const node = Array.from(element.querySelectorAll<HTMLButtonElement>('button')).find(
      (item) => item.textContent?.trim() === text,
    );
    if (!node) {
      throw new Error(`Missing button ${text}`);
    }
    return node;
  }

  function typeInto(selector: string, value: string): void {
    const node = field<HTMLInputElement | HTMLTextAreaElement>(selector);
    node.value = value;
    node.dispatchEvent(new Event('input'));
  }

  function checkArea(label: string): void {
    const checkbox = Array.from(element.querySelectorAll<HTMLLabelElement>('label.rl-check'))
      .find((item) => item.textContent?.trim() === label)
      ?.querySelector<HTMLInputElement>('input');
    if (!checkbox) {
      throw new Error(`Missing area ${label}`);
    }
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  it('sends the form as the PUT body: ordered areas, origins split by line and trimmed', () => {
    checkArea('Ventas');
    checkArea('Soporte');
    field<HTMLButtonElement>('button[aria-label="Subir Soporte"]').click();
    fixture.detectChanges();

    typeInto('#channel-welcome', 'Hola, ¿en qué te ayudamos?');
    typeInto('#channel-origins', '  https://tienda.cl  \n\n https://outlet.cl \n');
    const nameField = field<HTMLSelectElement>('#channel-name-field');
    nameField.value = 'HIDDEN';
    nameField.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    button('Guardar cambios').click();

    const request = http.expectOne({ method: 'PUT', url: '/api/panel/channels/ch-1' });
    expect(request.request.body).toEqual({
      name: 'Tienda Norte',
      welcomeMessage: 'Hola, ¿en qué te ayudamos?',
      nameField: 'HIDDEN',
      emailField: 'REQUIRED',
      rutField: 'OPTIONAL',
      allowedOrigins: ['https://tienda.cl', 'https://outlet.cl'],
      enabled: true,
      teamIds: ['t-soporte', 't-ventas'],
    });
    request.flush(norteChannel({ teamIds: ['t-soporte', 't-ventas'] }));
    fixture.detectChanges();
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Guardamos los cambios.',
    );
  });

  it('shows the snippet as preformatted text and the install hint without markup', () => {
    const snippet = field<HTMLElement>('pre.rl-code');

    expect(snippet.textContent).toContain('data-channel="pk_test_1"');
    expect(element.textContent).toContain(
      'Pégalo antes de </body> en tu tienda. En Shopify, en theme.liquid.',
    );
  });
});
