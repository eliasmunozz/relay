import { Holiday, HoursRange } from '../api/models';

export const MAX_RANGES_PER_DAY = 6;
export const HOLIDAY_NAME_MAX_LENGTH = 120;

export const RANGES_REQUIRED_MESSAGE = 'Completa la hora de inicio y de término.';
export const RANGES_ORDER_MESSAGE = 'La hora de término debe ser posterior a la de inicio.';
export const RANGES_OVERLAP_MESSAGE = 'Los tramos de un mismo día no pueden cruzarse.';
export const RANGES_LIMIT_MESSAGE = `Usa como máximo ${MAX_RANGES_PER_DAY} tramos por día.`;

/** ISO weekdays: 1 = lunes … 7 = domingo. */
export const WEEKDAYS: readonly { readonly value: number; readonly label: string }[] = [
  { value: 1, label: 'Lunes' },
  { value: 2, label: 'Martes' },
  { value: 3, label: 'Miércoles' },
  { value: 4, label: 'Jueves' },
  { value: 5, label: 'Viernes' },
  { value: 6, label: 'Sábado' },
  { value: 7, label: 'Domingo' },
];

export const WORKDAYS: readonly number[] = [1, 2, 3, 4, 5];

export interface TimeZoneOption {
  readonly value: string;
  readonly label: string;
}

/** The short list the panel offers. The company's current zone is added when it is not in the list. */
export const TIME_ZONES: readonly TimeZoneOption[] = [
  { value: 'America/Santiago', label: 'Chile continental (Santiago)' },
  { value: 'America/Punta_Arenas', label: 'Magallanes (Punta Arenas)' },
  { value: 'Pacific/Easter', label: 'Isla de Pascua' },
  { value: 'America/Lima', label: 'Perú (Lima)' },
  { value: 'America/Bogota', label: 'Colombia (Bogotá)' },
  { value: 'America/Mexico_City', label: 'México (Ciudad de México)' },
  { value: 'America/Argentina/Buenos_Aires', label: 'Argentina (Buenos Aires)' },
  { value: 'America/Sao_Paulo', label: 'Brasil (São Paulo)' },
  { value: 'Europe/Madrid', label: 'España (Madrid)' },
  { value: 'UTC', label: 'UTC' },
];

export function weekdayLabel(weekday: number): string {
  return WEEKDAYS.find((day) => day.value === weekday)?.label ?? `Día ${weekday}`;
}

/** The offered zones, plus the given one when the list does not have it. */
export function timeZoneOptions(current: string): TimeZoneOption[] {
  const offered = TIME_ZONES.some((option) => option.value === current);
  return offered ? [...TIME_ZONES] : [...TIME_ZONES, { value: current, label: current }];
}

/** "09:00:00" from the server becomes "09:00", the value of a time input. */
export function clockOf(time: string): string {
  return time.slice(0, 5);
}

/**
 * One range as the editor holds it. `key` identifies the row while it is edited, so the list keeps
 * its rows when one of them changes. Empty times mean the row is not filled in yet.
 */
export interface DraftRange {
  readonly key: number;
  readonly weekday: number;
  readonly opens: string;
  readonly closes: string;
}

let lastKey = 0;

export function draftRange(weekday: number, opens = '', closes = ''): DraftRange {
  lastKey += 1;
  return { key: lastKey, weekday, opens, closes };
}

/** The ranges of an area, sorted by weekday and opening, as the editor starts from them. */
export function draftFromRanges(ranges: readonly HoursRange[]): DraftRange[] {
  return sortRanges(ranges).map((range) =>
    draftRange(range.weekday, clockOf(range.opens), clockOf(range.closes)),
  );
}

/** The rows of one day, in the order they were added. */
export function draftDay(rows: readonly DraftRange[], weekday: number): DraftRange[] {
  return rows.filter((row) => row.weekday === weekday);
}

export function addDraftRange(rows: readonly DraftRange[], weekday: number): DraftRange[] {
  if (draftDay(rows, weekday).length >= MAX_RANGES_PER_DAY) {
    return [...rows];
  }
  return [...rows, draftRange(weekday)];
}

export function removeDraftRange(rows: readonly DraftRange[], key: number): DraftRange[] {
  return rows.filter((row) => row.key !== key);
}

/** Replaces the rows of the target days with copies of the source day. Nothing changes when the source is empty. */
export function copyDayRanges(
  rows: readonly DraftRange[],
  from: number,
  targets: readonly number[],
): DraftRange[] {
  const source = draftDay(rows, from);
  if (source.length === 0) {
    return [...rows];
  }
  const kept = rows.filter((row) => !targets.includes(row.weekday));
  const copies = targets.flatMap((weekday) =>
    source.map((row) => draftRange(weekday, row.opens, row.closes)),
  );
  return [...kept, ...copies];
}

/**
 * The first problem in the draft, with the same wording as the server, or null when it can be saved.
 * Ranges that touch (one closes when the next opens) do not overlap.
 */
export function draftError(rows: readonly DraftRange[]): string | null {
  for (const { value } of WEEKDAYS) {
    const day = draftDay(rows, value);
    if (day.some((row) => row.opens === '' || row.closes === '')) {
      return RANGES_REQUIRED_MESSAGE;
    }
    if (day.some((row) => row.closes <= row.opens)) {
      return RANGES_ORDER_MESSAGE;
    }
    if (day.length > MAX_RANGES_PER_DAY) {
      return RANGES_LIMIT_MESSAGE;
    }
    const byOpening = [...day].sort((a, b) => a.opens.localeCompare(b.opens));
    for (let index = 1; index < byOpening.length; index++) {
      if (byOpening[index].opens < byOpening[index - 1].closes) {
        return RANGES_OVERLAP_MESSAGE;
      }
    }
  }
  return null;
}

/** The PUT body of an area. Call it only with a draft that passed draftError. */
export function rangesOfDraft(rows: readonly DraftRange[]): HoursRange[] {
  return sortRanges(
    rows.map((row) => ({ weekday: row.weekday, opens: row.opens, closes: row.closes })),
  );
}

export interface DaySummary {
  readonly weekday: number;
  readonly label: string;
  /** "09:00 – 13:00" for each range of the day. */
  readonly times: readonly string[];
}

/** The saved ranges grouped by day, Monday first. Days without ranges are left out. */
export function daySummaries(ranges: readonly HoursRange[]): DaySummary[] {
  return WEEKDAYS.flatMap(({ value, label }) => {
    const times = sortRanges(ranges.filter((range) => range.weekday === value)).map(
      (range) => `${clockOf(range.opens)} – ${clockOf(range.closes)}`,
    );
    return times.length > 0 ? [{ weekday: value, label, times }] : [];
  });
}

/** Holidays by date, then by name. */
export function sortHolidays(holidays: readonly Holiday[]): Holiday[] {
  return [...holidays].sort(
    (a, b) => a.day.localeCompare(b.day) || a.name.localeCompare(b.name, 'es'),
  );
}

/** "2026-09-18" becomes "18 de septiembre de 2026". The date is built in UTC so no zone shifts it. */
export function holidayDayLabel(day: string): string {
  const [year, month, date] = day.split('-').map(Number);
  return new Intl.DateTimeFormat('es-CL', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, month - 1, date)));
}

export interface HolidayDraft {
  readonly day: string;
  readonly name: string;
}

export type HolidayField = keyof HolidayDraft;

export function holidayErrors(draft: HolidayDraft): Partial<Record<HolidayField, string>> {
  const errors: Partial<Record<HolidayField, string>> = {};
  if (draft.day === '') {
    errors.day = 'Elige el día.';
  }
  const name = draft.name.trim();
  if (name === '') {
    errors.name = 'Escribe el nombre del feriado.';
  } else if (name.length > HOLIDAY_NAME_MAX_LENGTH) {
    errors.name = `Usa como máximo ${HOLIDAY_NAME_MAX_LENGTH} caracteres.`;
  }
  return errors;
}

function sortRanges<T extends { readonly weekday: number; readonly opens: string }>(
  ranges: readonly T[],
): T[] {
  return [...ranges].sort((a, b) => a.weekday - b.weekday || a.opens.localeCompare(b.opens));
}
