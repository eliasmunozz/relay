import type { RlBarItem, RlSplitSegment, RlSplitTone } from '@relay/shared';
import {
  AiUnavailableReason,
  InsightReport,
  ReportCount,
  ReportFilter,
  ReportSummary,
  StructureView,
} from '../api/models';

export type ReportPeriod =
  'LAST_7_DAYS' | 'LAST_30_DAYS' | 'LAST_90_DAYS' | 'THIS_MONTH' | 'PREVIOUS_MONTH';

export const PERIOD_OPTIONS: readonly { readonly value: ReportPeriod; readonly label: string }[] = [
  { value: 'LAST_7_DAYS', label: 'Últimos 7 días' },
  { value: 'LAST_30_DAYS', label: 'Últimos 30 días' },
  { value: 'LAST_90_DAYS', label: 'Últimos 90 días' },
  { value: 'THIS_MONTH', label: 'Este mes' },
  { value: 'PREVIOUS_MONTH', label: 'Mes anterior' },
];

export const DEFAULT_PERIOD: ReportPeriod = 'LAST_30_DAYS';

const MONTHS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
const NUMBER = new Intl.NumberFormat('es-CL');
const DATE_TIME = new Intl.DateTimeFormat('es-CL', { dateStyle: 'medium', timeStyle: 'short' });

/** A selection in the period control, as its value. */
export function isReportPeriod(value: string): value is ReportPeriod {
  return PERIOD_OPTIONS.some((option) => option.value === value);
}

export function formatNumber(value: number): string {
  return NUMBER.format(value);
}

/** An ISO local date, yyyy-mm-dd. It is built from the local day, never through UTC. */
export function isoDay(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}

function localDay(year: number, month: number, day: number): Date {
  return new Date(year, month, day);
}

function span(from: Date, to: Date): { from: string; to: string } {
  return { from: isoDay(from), to: isoDay(to) };
}

/** The first and last day of a period, as ISO local dates. The "last N days" periods end today. */
export function periodRange(period: ReportPeriod, today: Date): { from: string; to: string } {
  const year = today.getFullYear();
  const month = today.getMonth();
  const day = today.getDate();
  switch (period) {
    case 'LAST_7_DAYS':
      return span(localDay(year, month, day - 6), localDay(year, month, day));
    case 'LAST_30_DAYS':
      return span(localDay(year, month, day - 29), localDay(year, month, day));
    case 'LAST_90_DAYS':
      return span(localDay(year, month, day - 89), localDay(year, month, day));
    case 'THIS_MONTH':
      return span(localDay(year, month, 1), localDay(year, month, day));
    case 'PREVIOUS_MONTH':
      return span(localDay(year, month - 1, 1), localDay(year, month, 0));
  }
}

/** The filter the server takes for a period, a site and an area (null means all of them). */
export function reportFilter(
  period: ReportPeriod,
  siteId: string | null,
  teamId: string | null,
  today: Date,
): ReportFilter {
  return { ...periodRange(period, today), siteId, teamId };
}

/** Minutes as the panel shows them: "menos de 1 min", "12 min", "1 h 5 min", "2 h". */
export function formatMinutes(minutes: number | null): string {
  if (minutes === null) {
    return '—';
  }
  if (minutes < 1) {
    return 'menos de 1 min';
  }
  const rounded = Math.round(minutes);
  if (rounded < 60) {
    return `${rounded} min`;
  }
  const hours = Math.floor(rounded / 60);
  const rest = rounded % 60;
  return rest === 0 ? `${hours} h` : `${hours} h ${rest} min`;
}

interface DayParts {
  readonly year: number;
  /** Zero-based month. */
  readonly month: number;
  readonly day: number;
}

function partsOf(isoDate: string): DayParts {
  const [year = '1970', month = '01', day = '01'] = isoDate.split('-');
  return { year: Number(year), month: Number(month) - 1, day: Number(day) };
}

/** A week's label from its Monday: "2026-10-05" becomes "5 oct". */
export function weekLabel(start: string): string {
  const { month, day } = partsOf(start);
  return `${day} ${MONTHS[month]}`;
}

/** A period as the reports show it: "1 oct – 30 oct 2026". */
export function periodLabel(from: string, to: string): string {
  const start = partsOf(from);
  const end = partsOf(to);
  const endText = `${end.day} ${MONTHS[end.month]} ${end.year}`;
  if (start.year === end.year) {
    return `${start.day} ${MONTHS[start.month]} – ${endText}`;
  }
  return `${start.day} ${MONTHS[start.month]} ${start.year} – ${endText}`;
}

export function aiUnavailableText(reason: AiUnavailableReason | null): string {
  switch (reason) {
    case 'NOT_CONFIGURED':
      return 'La IA no está configurada en el servidor, así que no se analizan conversaciones nuevas.';
    case 'DISABLED':
      return 'La IA no está activada para tu organización. Pídela al equipo de Relay.';
    case 'LIMIT_REACHED':
      return 'Tu organización llegó a su tope mensual de IA. Se renueva a comienzo de mes.';
    case null:
      return 'La IA no está disponible en este momento.';
  }
}

export function pendingText(pending: number): string {
  return pending === 1
    ? 'Hay 1 conversación cerrada sin analizar.'
    : `Hay ${formatNumber(pending)} conversaciones cerradas sin analizar.`;
}

export function analyzedNotice(analyzed: number): string {
  return analyzed === 1
    ? 'Se analizó 1 conversación.'
    : `Se analizaron ${formatNumber(analyzed)} conversaciones.`;
}

/** The sentiment codes the server sends, as the split bar tones. */
export function sentimentTone(key: string | null): RlSplitTone {
  switch (key) {
    case 'POSITIVE':
      return 'positive';
    case 'NEGATIVE':
      return 'negative';
    default:
      return 'neutral';
  }
}

export interface FilterOption {
  readonly id: string;
  readonly name: string;
}

/** Every site of every company, by name. */
export function siteOptions(structure: StructureView | null): FilterOption[] {
  const sites = (structure?.companies ?? []).flatMap((company) =>
    company.sites.map((site) => ({ id: site.id, name: site.name })),
  );
  return sites.sort((a, b) => a.name.localeCompare(b.name, 'es'));
}

/** Every team (área) of every company, by name. */
export function teamOptions(structure: StructureView | null): FilterOption[] {
  const teams = (structure?.companies ?? []).flatMap((company) =>
    company.teams.map((team) => ({ id: team.id, name: team.name })),
  );
  return teams.sort((a, b) => a.name.localeCompare(b.name, 'es'));
}

export interface KpiTile {
  readonly label: string;
  readonly value: string;
  readonly sub: string | null;
}

export function kpiTiles(summary: ReportSummary): readonly KpiTile[] {
  const sharePart =
    summary.analyzed === 0
      ? '—'
      : `${Math.round((summary.resolved / summary.analyzed) * 100)}% de las analizadas`;
  return [
    { label: 'Conversaciones', value: formatNumber(summary.conversations), sub: null },
    { label: 'Cerradas', value: formatNumber(summary.closed), sub: null },
    {
      label: 'Analizadas',
      value: formatNumber(summary.analyzed),
      sub: `de ${formatNumber(summary.closed)} cerradas`,
    },
    { label: 'Resueltas', value: formatNumber(summary.resolved), sub: sharePart },
    {
      label: 'Primera respuesta',
      value: formatMinutes(summary.firstResponseMinutes),
      sub: 'mediana',
    },
  ];
}

function barItems(counts: readonly ReportCount[]): RlBarItem[] {
  return counts.map((count) => ({ label: count.label, value: count.count }));
}

/** Free topics and products come as the model wrote them; they start with a capital on screen. */
export function capitalized(text: string): string {
  return text.charAt(0).toLocaleUpperCase('es') + text.slice(1);
}

function freeItems(counts: readonly ReportCount[]): RlBarItem[] {
  return counts.map((count) => ({ label: capitalized(count.label), value: count.count }));
}

/** Everything the summary charts draw, computed once per summary. */
export interface SummaryView {
  readonly conversations: number;
  readonly analyzed: number;
  readonly tiles: readonly KpiTile[];
  readonly weeks: readonly RlBarItem[];
  readonly categories: readonly RlBarItem[];
  readonly sentiment: readonly RlSplitSegment[];
  readonly kinds: readonly RlBarItem[];
  readonly topics: readonly RlBarItem[];
  readonly products: readonly RlBarItem[];
  readonly teams: readonly RlBarItem[];
}

export function summaryView(summary: ReportSummary): SummaryView {
  return {
    conversations: summary.conversations,
    analyzed: summary.analyzed,
    tiles: kpiTiles(summary),
    weeks: summary.weeks.map((week) => ({
      label: weekLabel(week.start),
      value: week.conversations,
    })),
    categories: barItems(summary.categories),
    sentiment: summary.sentiment.map((count) => ({
      label: count.label,
      value: count.count,
      tone: sentimentTone(count.key),
    })),
    kinds: barItems(summary.kinds),
    topics: freeItems(summary.topics),
    products: freeItems(summary.products),
    teams: barItems(summary.teams),
  };
}

/** The meta line of a report: period, scope and how many conversations the model read. */
export function reportMeta(report: InsightReport): string {
  const analyzed =
    report.analyzed === 1
      ? '1 conversación analizada'
      : `${formatNumber(report.analyzed)} conversaciones analizadas`;
  return `${periodLabel(report.from, report.to)} · ${report.scopeLabel} · ${analyzed}`;
}

export function generatedLine(report: InsightReport): string {
  const date = DATE_TIME.format(new Date(report.createdAt));
  return report.createdBy ? `Generado por ${report.createdBy} el ${date}` : `Generado el ${date}`;
}
