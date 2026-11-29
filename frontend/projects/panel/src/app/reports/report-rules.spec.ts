import { describe, expect, it } from 'vitest';
import { InsightReport, ReportSummary, StructureView } from '../api/models';
import {
  capitalized,
  formatMinutes,
  isoDay,
  kpiTiles,
  periodLabel,
  periodRange,
  reportMeta,
  reportFilter,
  siteOptions,
  summaryView,
  sentimentTone,
  teamOptions,
  weekLabel,
} from './report-rules';

const MARCH_15 = new Date(2026, 2, 15);

function summary(overrides: Partial<ReportSummary> = {}): ReportSummary {
  return {
    from: '2026-09-01',
    to: '2026-09-30',
    conversations: 42,
    closed: 30,
    analyzed: 24,
    resolved: 18,
    firstResponseMinutes: 8.5,
    categories: [{ key: 'cat-1', label: 'Envíos', count: 9 }],
    weeks: [{ start: '2026-09-28', conversations: 7 }],
    topics: [],
    products: [],
    sentiment: [
      { key: 'POSITIVE', label: 'Positivo', count: 12 },
      { key: 'NEUTRAL', label: 'Neutral', count: 0 },
      { key: 'NEGATIVE', label: 'Negativo', count: 12 },
    ],
    kinds: [],
    teams: [{ key: 't-ventas', label: 'Ventas', count: 20 }],
    ...overrides,
  };
}

describe('report rules', () => {
  describe('periodRange', () => {
    it('makes "mes anterior" the whole previous month', () => {
      expect(periodRange('PREVIOUS_MONTH', MARCH_15)).toEqual({
        from: '2026-02-01',
        to: '2026-02-28',
      });
    });

    it('ends the previous month in December when it is January', () => {
      expect(periodRange('PREVIOUS_MONTH', new Date(2026, 0, 10))).toEqual({
        from: '2025-12-01',
        to: '2025-12-31',
      });
    });

    it('runs "este mes" from the first day up to today', () => {
      expect(periodRange('THIS_MONTH', MARCH_15)).toEqual({ from: '2026-03-01', to: '2026-03-15' });
    });

    it('includes today in the last 30 days, which starts 29 days back', () => {
      expect(periodRange('LAST_30_DAYS', MARCH_15)).toEqual({
        from: '2026-02-14',
        to: '2026-03-15',
      });
    });

    it('counts 7 and 90 days back from today, today included', () => {
      expect(periodRange('LAST_7_DAYS', MARCH_15)).toEqual({
        from: '2026-03-09',
        to: '2026-03-15',
      });
      expect(periodRange('LAST_90_DAYS', MARCH_15)).toEqual({
        from: '2025-12-16',
        to: '2026-03-15',
      });
    });

    it('writes local dates, not the UTC day, for the start of a day', () => {
      expect(isoDay(new Date(2026, 9, 5, 0, 30))).toBe('2026-10-05');
    });
  });

  it('builds the filter the server takes from the period and the picks', () => {
    expect(reportFilter('LAST_7_DAYS', 'site-norte', null, MARCH_15)).toEqual({
      from: '2026-03-09',
      to: '2026-03-15',
      siteId: 'site-norte',
      teamId: null,
    });
  });

  describe('formatMinutes', () => {
    it('shows a dash when nothing was answered', () => {
      expect(formatMinutes(null)).toBe('—');
    });

    it('says less than a minute below 1', () => {
      expect(formatMinutes(0.4)).toBe('menos de 1 min');
    });

    it('shows minutes below an hour, rounded', () => {
      expect(formatMinutes(12)).toBe('12 min');
      expect(formatMinutes(8.5)).toBe('9 min');
      expect(formatMinutes(59.4)).toBe('59 min');
    });

    it('shows hours and minutes from an hour on', () => {
      expect(formatMinutes(65)).toBe('1 h 5 min');
      expect(formatMinutes(120)).toBe('2 h');
      expect(formatMinutes(59.6)).toBe('1 h');
    });
  });

  it('labels a week by its Monday, in short Spanish', () => {
    expect(weekLabel('2026-10-05')).toBe('5 oct');
    expect(weekLabel('2026-01-12')).toBe('12 ene');
    expect(weekLabel('2026-12-28')).toBe('28 dic');
  });

  it('gives the period of a report with the year once at the end', () => {
    expect(periodLabel('2026-10-01', '2026-10-30')).toBe('1 oct – 30 oct 2026');
    expect(periodLabel('2026-12-01', '2027-01-15')).toBe('1 dic 2026 – 15 ene 2027');
  });

  describe('kpiTiles', () => {
    it('shows the counts, the share of resolved ones and the median answer', () => {
      expect(kpiTiles(summary())).toEqual([
        { label: 'Conversaciones', value: '42', sub: null },
        { label: 'Cerradas', value: '30', sub: null },
        { label: 'Analizadas', value: '24', sub: 'de 30 cerradas' },
        { label: 'Resueltas', value: '18', sub: '75% de las analizadas' },
        { label: 'Primera respuesta', value: '9 min', sub: 'mediana' },
      ]);
    });

    it('shows a dash for the share when nothing was analyzed', () => {
      const tiles = kpiTiles(summary({ analyzed: 0, resolved: 0, firstResponseMinutes: null }));

      expect(tiles[3]?.sub).toBe('—');
      expect(tiles[4]?.value).toBe('—');
    });
  });

  it('maps sentiment codes to tones and keeps neutral for anything else', () => {
    expect([
      sentimentTone('POSITIVE'),
      sentimentTone('NEUTRAL'),
      sentimentTone('NEGATIVE'),
    ]).toEqual(['positive', 'neutral', 'negative']);
    expect(sentimentTone(null)).toBe('neutral');
  });

  it('builds the chart items of a summary', () => {
    const view = summaryView(summary());

    expect(view.weeks).toEqual([{ label: '28 sep', value: 7 }]);
    expect(view.categories).toEqual([{ label: 'Envíos', value: 9 }]);
    expect(view.sentiment.map((segment) => [segment.label, segment.tone])).toEqual([
      ['Positivo', 'positive'],
      ['Neutral', 'neutral'],
      ['Negativo', 'negative'],
    ]);
    expect(view.teams).toEqual([{ label: 'Ventas', value: 20 }]);
  });

  it('lists every site and every area of every company by name', () => {
    const structure: StructureView = {
      companies: [
        {
          id: 'co-norte',
          name: 'Norte',
          sites: [{ id: 'site-b', name: 'Outlet', url: null, channel: null }],
          teams: [{ id: 't-ventas', name: 'Ventas' }],
        },
        {
          id: 'co-sur',
          name: 'Sur',
          sites: [{ id: 'site-a', name: 'Tienda Sur', url: null, channel: null }],
          teams: [{ id: 't-soporte', name: 'Soporte' }],
        },
      ],
    };

    expect(siteOptions(structure).map((site) => site.id)).toEqual(['site-b', 'site-a']);
    expect(teamOptions(structure).map((team) => team.name)).toEqual(['Soporte', 'Ventas']);
    expect(siteOptions(null)).toEqual([]);
  });

  it('describes a report with its period, scope and analyzed conversations', () => {
    const report: InsightReport = {
      id: 'rep-1',
      from: '2026-10-01',
      to: '2026-10-30',
      scopeLabel: 'Todos los sitios',
      conversations: 80,
      analyzed: 1,
      headline: 'Titular',
      findings: [],
      recommendations: [],
      createdBy: null,
      createdAt: '2026-10-31T12:00:00Z',
    };

    expect(reportMeta(report)).toBe(
      '1 oct – 30 oct 2026 · Todos los sitios · 1 conversación analizada',
    );
    expect(reportMeta({ ...report, analyzed: 12 })).toMatch(/12 conversaciones analizadas$/);
  });

  it('starts free topics and products with a capital', () => {
    expect(capitalized('chaqueta Torres Pro')).toBe('Chaqueta Torres Pro');
    expect(capitalized('ñandú')).toBe('Ñandú');
    expect(capitalized('')).toBe('');
  });
});
