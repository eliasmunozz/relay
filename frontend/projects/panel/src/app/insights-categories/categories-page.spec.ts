import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { InsightCategory, InsightsStatus } from '../api/models';
import { CategoriesPage } from './categories-page';

const COMPRA: InsightCategory = {
  id: 'c-compra',
  name: 'Compra',
  description: 'Quiere comprar o pregunta por un producto',
};
const ENVIOS: InsightCategory = { id: 'c-envios', name: 'Envíos', description: null };
const OTRO: InsightCategory = { id: 'c-otro', name: 'Otro', description: null };
const AI_ON: InsightsStatus = { aiAvailable: true, aiReason: null, pending: 0 };
const AI_OFF: InsightsStatus = { aiAvailable: false, aiReason: 'DISABLED', pending: 3 };

describe('CategoriesPage', () => {
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [CategoriesPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function render(
    categories: InsightCategory[] = [COMPRA, ENVIOS, OTRO],
    status: InsightsStatus = AI_ON,
  ): ComponentFixture<CategoriesPage> {
    const fixture = TestBed.createComponent(CategoriesPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/panel/insights/categories').flush(categories);
    http.expectOne('/api/panel/insights/status').flush(status);
    fixture.detectChanges();
    return fixture;
  }

  /** Dialogs render in the CDK overlay, outside the fixture. */
  function overlay(): HTMLElement {
    return document.querySelector('.cdk-overlay-container') as HTMLElement;
  }

  function buttonByLabel(label: string): HTMLButtonElement {
    const button = element.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`);
    if (!button) {
      throw new Error(`Missing button ${label}`);
    }
    return button;
  }

  /** Clicks a button that opens a dialog and renders the dialog's form. */
  function openDialog(fixture: ComponentFixture<CategoriesPage>, button: HTMLButtonElement): void {
    button.click();
    fixture.detectChanges();
    fixture.detectChanges();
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

  /** The category names in the table, in order. */
  function rowNames(): string[] {
    return Array.from(element.querySelectorAll<HTMLElement>('tbody tr b'), (name) =>
      name.textContent?.trim(),
    );
  }

  function typeInto(selector: string, value: string): void {
    const field = overlay().querySelector<HTMLInputElement | HTMLTextAreaElement>(selector);
    if (!field) {
      throw new Error(`Missing ${selector}`);
    }
    field.value = value;
    field.dispatchEvent(new Event('input'));
  }

  function submitDialog(fixture: ComponentFixture<CategoriesPage>): void {
    overlay().querySelector('form')?.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  }

  it('lists the categories in the server order and names the ones without description', () => {
    render();

    expect(rowNames()).toEqual(['Compra', 'Envíos', 'Otro']);
    expect(element.textContent).toContain('Quiere comprar o pregunta por un producto');
    expect(element.textContent).toContain('Sin descripción');
    expect(element.querySelector('rl-alert[data-tone="info"]')).toBeNull();
  });

  it('shows the AI-off band when AI is not available for the organization', () => {
    render([COMPRA], AI_OFF);

    const band = element.querySelector('rl-alert[data-tone="info"]');
    expect(band?.textContent).toContain('La IA no está activa para tu organización');
  });

  it('creates a category before "Otro" and sends an empty description as null', () => {
    const fixture = render();

    openDialog(fixture, buttonNamed('Nueva categoría'));
    typeInto('#category-name', 'Reclamos');
    typeInto('#category-description', '   ');
    submitDialog(fixture);

    const request = http.expectOne({ method: 'POST', url: '/api/panel/insights/categories' });
    expect(request.request.body).toEqual({ name: 'Reclamos', description: null });
    request.flush({ id: 'c-reclamos', name: 'Reclamos', description: null });
    fixture.detectChanges();

    expect(rowNames()).toEqual(['Compra', 'Envíos', 'Reclamos', 'Otro']);
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Categoría creada.',
    );
  });

  it('shows the server field error next to the name when the name is taken', () => {
    const fixture = render();

    openDialog(fixture, buttonNamed('Nueva categoría'));
    typeInto('#category-name', 'Compra');
    submitDialog(fixture);

    http
      .expectOne({ method: 'POST', url: '/api/panel/insights/categories' })
      .flush(
        { errors: { name: 'Ya existe una categoría con ese nombre.' } },
        { status: 400, statusText: 'Bad Request' },
      );
    fixture.detectChanges();

    expect(overlay().querySelector('.rl-field-error')?.textContent).toContain(
      'Ya existe una categoría con ese nombre.',
    );
    expect(rowNames()).toEqual(['Compra', 'Envíos', 'Otro']);
  });

  it('edits a category in place with a PUT', () => {
    const fixture = render();

    openDialog(fixture, buttonByLabel('Editar Compra'));
    expect(overlay().querySelector<HTMLInputElement>('#category-name')?.value).toBe('Compra');
    typeInto('#category-name', 'Compras');
    submitDialog(fixture);

    const request = http.expectOne({
      method: 'PUT',
      url: '/api/panel/insights/categories/c-compra',
    });
    expect(request.request.body).toEqual({
      name: 'Compras',
      description: 'Quiere comprar o pregunta por un producto',
    });
    request.flush({ ...COMPRA, name: 'Compras' });
    fixture.detectChanges();

    expect(rowNames()).toEqual(['Compras', 'Envíos', 'Otro']);
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Categoría actualizada.',
    );
  });

  it('deletes a category only after the confirmation', () => {
    const fixture = render();

    openDialog(fixture, buttonByLabel('Eliminar Envíos'));
    expect(overlay().textContent).toContain(
      'Las conversaciones ya clasificadas en «Envíos» quedarán sin categoría.',
    );
    http.expectNone({ method: 'DELETE' });

    overlay().querySelector<HTMLButtonElement>('[data-confirm]')?.click();
    fixture.detectChanges();

    http
      .expectOne({ method: 'DELETE', url: '/api/panel/insights/categories/c-envios' })
      .flush(null);
    fixture.detectChanges();

    expect(rowNames()).toEqual(['Compra', 'Otro']);
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Categoría eliminada.',
    );
  });
});
