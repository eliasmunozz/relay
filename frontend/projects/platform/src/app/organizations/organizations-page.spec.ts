import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { OrganizationSummary } from '../api/models';
import { OrganizationsPage } from './organizations-page';

const LIST = '/api/platform/organizations';

const ACTIVE: OrganizationSummary = {
  id: 'org-1',
  name: 'Tienda Norte',
  slug: 'tienda-norte',
  status: 'ACTIVE',
  createdAt: '2026-10-01T10:00:00Z',
};

const SUSPENDED: OrganizationSummary = {
  id: 'org-2',
  name: 'Casa Nativa',
  slug: 'casa-nativa',
  status: 'SUSPENDED',
  createdAt: '2026-10-02T10:00:00Z',
};

describe('OrganizationsPage', () => {
  let fixture: ComponentFixture<OrganizationsPage>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [OrganizationsPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    fixture = TestBed.createComponent(OrganizationsPage);
    http = TestBed.inject(HttpTestingController);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  /** Menus and dialogs render in the CDK overlay, outside the fixture. */
  function overlay(): HTMLElement {
    return document.querySelector('.cdk-overlay-container') as HTMLElement;
  }

  function flushList(list: OrganizationSummary[]): void {
    http.expectOne(LIST).flush(list);
    fixture.detectChanges();
  }

  function rows(): HTMLTableRowElement[] {
    return Array.from(element.querySelectorAll<HTMLTableRowElement>('tbody tr'));
  }

  it('lists each organization with its status', () => {
    flushList([ACTIVE, SUSPENDED]);

    const [norte, nativa] = rows();
    expect(norte?.textContent).toContain('Tienda Norte');
    expect(norte?.textContent).toContain('tienda-norte');
    expect(norte?.querySelector('rl-badge')?.textContent?.trim()).toBe('Activa');
    expect(nativa?.querySelector('rl-badge')?.textContent?.trim()).toBe('Suspendida');
  });

  it('filters the organizations by name or identifier', () => {
    flushList([ACTIVE, SUSPENDED]);
    const search = element.querySelector('input[type="search"]') as HTMLInputElement;

    search.value = 'casa';
    search.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(rows().map((row) => row.textContent)).toEqual([expect.stringContaining('Casa Nativa')]);

    search.value = 'zzz';
    search.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(element.querySelector('.rl-grid-empty')?.textContent?.trim()).toBe(
      'No hay organizaciones que coincidan con la búsqueda.',
    );
  });

  it('suspends an organization only after confirming in the dialog', () => {
    flushList([ACTIVE, SUSPENDED]);

    element
      .querySelector<HTMLButtonElement>('button[aria-label="Acciones de Tienda Norte"]')
      ?.click();
    fixture.detectChanges();
    overlay().querySelector<HTMLButtonElement>('[role="menuitem"]:not(a)')?.click();
    fixture.detectChanges();

    const confirm = overlay().querySelector<HTMLButtonElement>('[data-confirm]');
    expect(confirm?.textContent?.trim()).toBe('Suspender');
    http.expectNone({ method: 'POST', url: `${LIST}/org-1/suspend` });

    confirm?.click();
    http
      .expectOne({ method: 'POST', url: `${LIST}/org-1/suspend` })
      .flush({ ...ACTIVE, status: 'SUSPENDED' });
    fixture.detectChanges();

    expect(overlay().querySelector('[data-confirm]')).toBeNull();
    expect(rows()[0]?.querySelector('rl-badge')?.textContent?.trim()).toBe('Suspendida');
  });
});
