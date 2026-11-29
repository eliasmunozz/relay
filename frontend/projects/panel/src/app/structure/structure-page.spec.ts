import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { StructureView } from '../api/models';
import { oneCompanyStructure, twoCompanyStructure } from '../testing/structure-fixtures';
import { StructurePage } from './structure-page';

describe('StructurePage', () => {
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [StructurePage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function render(structure: StructureView): ComponentFixture<StructurePage> {
    const fixture = TestBed.createComponent(StructurePage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/panel/structure').flush(structure);
    fixture.detectChanges();
    return fixture;
  }

  /** Section titles with their level, without their count (the count sits in a `.rl-sub`). */
  function headings(): string[] {
    return Array.from(
      element.querySelectorAll<HTMLElement>('.rl-section-title :is(h2, h3)'),
      (node) => {
        const title = node.cloneNode(true) as HTMLElement;
        title.querySelector('.rl-sub')?.remove();
        return `${node.tagName.toLowerCase()} ${(title.textContent ?? '').trim()}`;
      },
    );
  }

  it('hides the company level with one company and shows the sites and areas sections', () => {
    render(oneCompanyStructure());

    expect(headings()).toEqual(['h2 Sitios', 'h2 Áreas']);
    expect(element.textContent).not.toContain('Empresa Norte');
    expect(element.textContent).toContain('Agregar empresa');
  });

  it('shows one section per company with its own sites and areas when there are several companies', () => {
    render(twoCompanyStructure());

    expect(headings()).toEqual([
      'h2 Empresa Norte',
      'h3 Sitios',
      'h3 Áreas',
      'h2 Empresa Sur',
      'h3 Sitios',
      'h3 Áreas',
    ]);
    expect(element.textContent).toContain('Agregar empresa');
  });

  it('names the web chat state of each site and offers to create or configure it', () => {
    render(oneCompanyStructure());

    const rows = Array.from(element.querySelectorAll<HTMLElement>('tbody tr'));
    const norte = rows.find((row) => row.textContent?.includes('Tienda Norte'));
    const outlet = rows.find((row) => row.textContent?.includes('Outlet Norte'));
    expect(norte?.textContent).toContain('Chat web activo');
    expect(norte?.querySelector('a[href="/ajustes/canales/ch-1"]')).not.toBeNull();
    expect(outlet?.textContent).toContain('Sin chat web');
    expect(outlet?.textContent).toContain('Crear chat web');
  });

  it('opens site links in a new tab without leaking the opener', () => {
    render(oneCompanyStructure());

    const link = element.querySelector<HTMLAnchorElement>('a[href="https://tienda.cl"]');
    expect(link?.getAttribute('target')).toBe('_blank');
    expect(link?.getAttribute('rel')).toBe('noopener noreferrer');
  });
});
