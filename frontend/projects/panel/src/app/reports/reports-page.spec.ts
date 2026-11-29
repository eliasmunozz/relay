import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { InsightReport, InsightsStatus, ReportSummary, Role } from '../api/models';
import { SessionState } from '../api/session-state';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { panelSession } from '../testing/session-fixtures';
import { oneCompanyStructure } from '../testing/structure-fixtures';
import { ReportsPage } from './reports-page';

const STRUCTURE_URL = '/api/panel/structure';
const STATUS_URL = '/api/panel/insights/status';
const SUMMARY_URL = '/api/panel/insights/summary';
const REPORTS_URL = '/api/panel/insights/reports';
const ANALYZE_URL = '/api/panel/insights/analyze';

const AVAILABLE: InsightsStatus = { aiAvailable: true, aiReason: null, pending: 0 };

function summary(overrides: Partial<ReportSummary> = {}): ReportSummary {
  return {
    from: '2026-09-18',
    to: '2026-10-17',
    conversations: 42,
    closed: 30,
    analyzed: 24,
    resolved: 18,
    firstResponseMinutes: 8.5,
    categories: [{ key: 'cat-1', label: 'Envíos', count: 9 }],
    weeks: [{ start: '2026-09-28', conversations: 7 }],
    topics: [{ key: null, label: 'Cambios', count: 4 }],
    products: [],
    sentiment: [
      { key: 'POSITIVE', label: 'Positivo', count: 12 },
      { key: 'NEUTRAL', label: 'Neutral', count: 0 },
      { key: 'NEGATIVE', label: 'Negativo', count: 12 },
    ],
    kinds: [{ key: 'QUESTION', label: 'Consulta', count: 15 }],
    teams: [{ key: 't-ventas', label: 'Ventas', count: 20 }],
    ...overrides,
  };
}

function report(overrides: Partial<InsightReport> = {}): InsightReport {
  return {
    id: 'rep-1',
    from: '2026-10-01',
    to: '2026-10-30',
    scopeLabel: 'Todos los sitios',
    conversations: 42,
    analyzed: 24,
    headline: 'Los envíos concentran las consultas',
    findings: [{ title: 'Envíos', detail: 'Ocho de cada diez consultas.' }],
    recommendations: ['Publicar los plazos de despacho.'],
    createdBy: 'Ana Pérez',
    createdAt: '2026-10-18T10:00:00Z',
    ...overrides,
  };
}

describe('ReportsPage', () => {
  let fixture: ComponentFixture<ReportsPage>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ReportsPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function setRole(role: Role): void {
    TestBed.inject(SessionState).setSession(panelSession('READY', { role }));
  }

  /** Renders the page as an owner and answers the four first requests. */
  function render(
    options: { status?: InsightsStatus; summary?: ReportSummary; reports?: InsightReport[] } = {},
  ): void {
    setRole('OWNER');
    fixture = TestBed.createComponent(ReportsPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne(STRUCTURE_URL).flush(oneCompanyStructure());
    http.expectOne(STATUS_URL).flush(options.status ?? AVAILABLE);
    http.expectOne(REPORTS_URL).flush(options.reports ?? []);
    http.expectOne(isSummary).flush(options.summary ?? summary());
    fixture.detectChanges();
  }

  function isSummary(request: { method: string; url: string }): boolean {
    return request.method === 'GET' && request.url === SUMMARY_URL;
  }

  function buttonIn(scope: ParentNode, label: string): HTMLButtonElement {
    const found = Array.from(scope.querySelectorAll<HTMLButtonElement>('button')).find(
      (button) => button.textContent?.trim() === label,
    );
    if (!found) {
      throw new Error(`Missing button ${label}`);
    }
    return found;
  }

  function setValue(select: HTMLSelectElement, value: string): void {
    select.value = value;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  it('shows an agent the empty state and makes no request', () => {
    setRole('AGENT');
    fixture = TestBed.createComponent(ReportsPage);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();

    expect(element.querySelector('rl-empty-state h2')?.textContent).toContain('Reportes');
    expect(element.querySelector('rl-empty-state p')?.textContent).toContain(
      'Los reportes son para propietarios y administradores de la organización.',
    );
    expect(http.match(() => true)).toEqual([]);
  });

  it('loads the numbers of the period for an owner and shows them', () => {
    render();

    const numbers = Array.from(element.querySelectorAll('.kpi-value'), (node) => node.textContent);
    expect(numbers.map((text) => text?.trim())).toEqual(['42', '30', '24', '18', '9 min']);
    expect(
      Array.from(element.querySelectorAll('.kpi-sub'), (node) => node.textContent?.trim()),
    ).toEqual(['de 30 cerradas', '75% de las analizadas', 'mediana']);
    expect(
      Array.from(element.querySelectorAll('.rl-bar-label'), (node) => node.textContent),
    ).toContain('Envíos');
  });

  it('asks for the summary of the site picked, and only that', () => {
    render();

    const select = element.querySelector<HTMLSelectElement>('#reports-site');
    if (!select) {
      throw new Error('Missing site filter');
    }
    setValue(select, 'site-norte');

    const request = http.expectOne(isSummary);
    expect(request.request.params.get('siteId')).toBe('site-norte');
    expect(request.request.params.has('teamId')).toBe(false);
    request.flush(summary());
    fixture.detectChanges();
  });

  it('analyzes the pending conversations now, then reloads the status and the summary', () => {
    render({ status: { aiAvailable: true, aiReason: null, pending: 3 } });

    buttonIn(element, 'Analizar ahora').click();
    fixture.detectChanges();
    expect(buttonIn(element, 'Analizando…').disabled).toBe(true);

    http
      .expectOne({ method: 'POST', url: ANALYZE_URL })
      .flush({ analyzed: 3, failed: 0, pending: 0, stopped: false });
    http.expectOne(STATUS_URL).flush(AVAILABLE);
    http.expectOne(isSummary).flush(summary({ analyzed: 27 }));
    fixture.detectChanges();

    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Se analizaron 3 conversaciones.',
    );
    expect(element.textContent).not.toContain('Analizar ahora');
  });

  it('generates a report, puts it first, and shows its text as plain text', () => {
    render({ reports: [report({ id: 'rep-old', headline: 'Informe anterior' })] });

    buttonIn(element, 'Generar informe del periodo').click();
    const create = http.expectOne({ method: 'POST', url: REPORTS_URL });
    expect(create.request.body).toEqual(expect.objectContaining({ siteId: null, teamId: null }));
    create.flush(
      report({
        id: 'rep-new',
        headline: 'Ventas <b>x</b> suben',
        createdBy: null,
      }),
    );
    fixture.detectChanges();

    const articles = Array.from(element.querySelectorAll('article.report'));
    expect(articles).toHaveLength(2);
    expect(articles[0]?.querySelector('h3')?.textContent).toBe('Ventas <b>x</b> suben');
    expect(articles[0]?.querySelector('b')).toBeNull();
    expect(articles[0]?.textContent).toContain('Generado el ');
    expect(element.querySelectorAll('rl-fold')).toHaveLength(1);
  });

  it('explains that AI is off for the organization and keeps the report button off', () => {
    render({ status: { aiAvailable: false, aiReason: 'DISABLED', pending: 4 } });

    expect(element.querySelector('rl-alert[data-tone="warning"]')?.textContent).toContain(
      'La IA no está activada para tu organización. Pídela al equipo de Relay.',
    );
    expect(element.querySelector('rl-alert[data-tone="info"]')).toBeNull();
    expect(buttonIn(element, 'Generar informe del periodo').disabled).toBe(true);
  });
});
