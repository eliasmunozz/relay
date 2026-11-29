import { describe, expect, it } from 'vitest';
import { Holiday, HoursRange } from '../api/models';
import {
  DraftRange,
  MAX_RANGES_PER_DAY,
  RANGES_LIMIT_MESSAGE,
  RANGES_OVERLAP_MESSAGE,
  RANGES_ORDER_MESSAGE,
  RANGES_REQUIRED_MESSAGE,
  addDraftRange,
  clockOf,
  copyDayRanges,
  daySummaries,
  draftDay,
  draftError,
  draftFromRanges,
  draftRange,
  holidayDayLabel,
  holidayErrors,
  rangesOfDraft,
  removeDraftRange,
  sortHolidays,
  timeZoneOptions,
  weekdayLabel,
} from './schedule-rules';

function range(weekday: number, opens: string, closes: string): HoursRange {
  return { weekday, opens, closes };
}

describe('schedule rules', () => {
  it('cuts the seconds the server adds to a time', () => {
    expect(clockOf('09:00:00')).toBe('09:00');
    expect(clockOf('09:30')).toBe('09:30');
  });

  it('names the weekdays from lunes (1) to domingo (7)', () => {
    expect(weekdayLabel(1)).toBe('Lunes');
    expect(weekdayLabel(3)).toBe('Miércoles');
    expect(weekdayLabel(7)).toBe('Domingo');
  });

  it('starts the editor from the saved ranges, sorted by day and opening, without seconds', () => {
    const rows = draftFromRanges([
      range(6, '10:00:00', '14:00:00'),
      range(1, '15:00:00', '19:00:00'),
      range(1, '09:00:00', '13:00:00'),
    ]);

    expect(rows.map(({ weekday, opens, closes }) => [weekday, opens, closes])).toEqual([
      [1, '09:00', '13:00'],
      [1, '15:00', '19:00'],
      [6, '10:00', '14:00'],
    ]);
  });

  it('gives every row its own key', () => {
    const rows = [draftRange(1), draftRange(1), draftRange(2)];
    expect(new Set(rows.map((row) => row.key)).size).toBe(3);
  });

  it('adds a row to a day until the day has the maximum, and removes rows by key', () => {
    let rows: DraftRange[] = [];
    for (let index = 0; index < MAX_RANGES_PER_DAY + 2; index++) {
      rows = addDraftRange(rows, 2);
    }
    expect(draftDay(rows, 2)).toHaveLength(MAX_RANGES_PER_DAY);

    const first = draftDay(rows, 2)[0];
    const without = removeDraftRange(rows, first.key);
    expect(without).toHaveLength(MAX_RANGES_PER_DAY - 1);
    expect(without.some((row) => row.key === first.key)).toBe(false);
  });

  it('accepts ranges that touch and ranges given in any order', () => {
    const rows = [
      draftRange(1, '13:00', '15:00'),
      draftRange(1, '09:00', '13:00'),
      draftRange(2, '09:00', '18:00'),
    ];
    expect(draftError(rows)).toBeNull();
  });

  it('asks for both times of every range', () => {
    expect(draftError([draftRange(1, '09:00', '')])).toBe(RANGES_REQUIRED_MESSAGE);
    expect(draftError([draftRange(1, '', '13:00')])).toBe(RANGES_REQUIRED_MESSAGE);
  });

  it('requires the closing time to be after the opening one', () => {
    expect(draftError([draftRange(1, '13:00', '13:00')])).toBe(RANGES_ORDER_MESSAGE);
    expect(draftError([draftRange(1, '13:00', '09:00')])).toBe(RANGES_ORDER_MESSAGE);
  });

  it('does not allow ranges of the same day to overlap, whatever their order', () => {
    const rows = [
      draftRange(1, '09:00', '20:00'),
      draftRange(1, '10:00', '11:00'),
      draftRange(1, '12:00', '13:00'),
    ];
    expect(draftError(rows)).toBe(RANGES_OVERLAP_MESSAGE);
  });

  it('allows the same hours on different days', () => {
    expect(
      draftError([draftRange(1, '09:00', '13:00'), draftRange(2, '09:00', '13:00')]),
    ).toBeNull();
  });

  it('caps a day at the maximum number of ranges', () => {
    const rows = Array.from({ length: MAX_RANGES_PER_DAY + 1 }, (_, index) =>
      draftRange(3, `${String(index).padStart(2, '0')}:00`, `${String(index).padStart(2, '0')}:30`),
    );
    expect(draftError(rows)).toBe(RANGES_LIMIT_MESSAGE);
  });

  it('copies the rows of Monday to the other workdays, replacing what they had', () => {
    const rows = [
      draftRange(1, '09:00', '13:00'),
      draftRange(1, '15:00', '19:00'),
      draftRange(3, '10:00', '11:00'),
      draftRange(6, '10:00', '14:00'),
    ];

    const copied = copyDayRanges(rows, 1, [2, 3, 4, 5]);

    expect(draftDay(copied, 2).map((row) => [row.opens, row.closes])).toEqual([
      ['09:00', '13:00'],
      ['15:00', '19:00'],
    ]);
    expect(draftDay(copied, 3).map((row) => [row.opens, row.closes])).toEqual([
      ['09:00', '13:00'],
      ['15:00', '19:00'],
    ]);
    expect(draftDay(copied, 5)).toHaveLength(2);
    expect(draftDay(copied, 1)).toHaveLength(2);
    expect(draftDay(copied, 6)).toHaveLength(1);
  });

  it('leaves the rows alone when Monday is empty', () => {
    const rows = [draftRange(2, '09:00', '13:00')];
    expect(copyDayRanges(rows, 1, [2, 3, 4, 5])).toEqual(rows);
  });

  it('sends the ranges sorted, with "HH:mm" times', () => {
    const rows = [
      draftRange(2, '15:00', '19:00'),
      draftRange(1, '09:00', '13:00'),
      draftRange(2, '09:00', '12:00'),
    ];
    expect(rangesOfDraft(rows)).toEqual([
      { weekday: 1, opens: '09:00', closes: '13:00' },
      { weekday: 2, opens: '09:00', closes: '12:00' },
      { weekday: 2, opens: '15:00', closes: '19:00' },
    ]);
  });

  it('groups the saved ranges by day, Monday first, and leaves out days without ranges', () => {
    const summaries = daySummaries([
      range(6, '10:00:00', '14:00:00'),
      range(1, '15:00:00', '19:00:00'),
      range(1, '09:00:00', '13:00:00'),
    ]);

    expect(summaries).toEqual([
      { weekday: 1, label: 'Lunes', times: ['09:00 – 13:00', '15:00 – 19:00'] },
      { weekday: 6, label: 'Sábado', times: ['10:00 – 14:00'] },
    ]);
    expect(daySummaries([])).toEqual([]);
  });

  it('shows a holiday date in Spanish, without moving it to another day', () => {
    expect(holidayDayLabel('2026-09-18')).toBe('18 de septiembre de 2026');
    expect(holidayDayLabel('2026-12-25')).toBe('25 de diciembre de 2026');
    expect(holidayDayLabel('2027-01-01')).toBe('1 de enero de 2027');
  });

  it('sorts holidays by date', () => {
    const holidays: Holiday[] = [
      { id: 'b', day: '2026-12-25', name: 'Navidad' },
      { id: 'a', day: '2026-09-18', name: 'Fiestas Patrias' },
    ];
    expect(sortHolidays(holidays).map((holiday) => holiday.id)).toEqual(['a', 'b']);
  });

  it('asks for the day and a name of at most 120 characters for a holiday', () => {
    expect(holidayErrors({ day: '', name: '  ' })).toEqual({
      day: 'Elige el día.',
      name: 'Escribe el nombre del feriado.',
    });
    expect(holidayErrors({ day: '2026-09-18', name: 'a'.repeat(121) })).toEqual({
      name: 'Usa como máximo 120 caracteres.',
    });
    expect(holidayErrors({ day: '2026-09-18', name: 'a'.repeat(120) })).toEqual({});
  });

  it('offers the short list, and adds the company zone when the list does not have it', () => {
    expect(timeZoneOptions('America/Santiago')).toHaveLength(10);

    const options = timeZoneOptions('America/Montevideo');
    expect(options).toHaveLength(11);
    expect(options.at(-1)).toEqual({ value: 'America/Montevideo', label: 'America/Montevideo' });
  });
});
