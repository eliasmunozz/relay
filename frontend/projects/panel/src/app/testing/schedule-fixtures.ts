import { CompanySchedule } from '../api/models';

/** Company Norte's schedule as the server answers it: Soporte has ranges, Ventas attends always. */
export function norteSchedule(overrides: Partial<CompanySchedule> = {}): CompanySchedule {
  return {
    timeZone: 'America/Santiago',
    holidays: [
      { id: 'hol-2', day: '2026-12-25', name: 'Navidad' },
      { id: 'hol-1', day: '2026-09-18', name: 'Fiestas Patrias' },
    ],
    teams: [
      {
        teamId: 't-soporte',
        teamName: 'Soporte',
        ranges: [
          { weekday: 1, opens: '09:00:00', closes: '13:00:00' },
          { weekday: 1, opens: '15:00:00', closes: '19:00:00' },
          { weekday: 6, opens: '10:00:00', closes: '14:00:00' },
        ],
      },
      { teamId: 't-ventas', teamName: 'Ventas', ranges: [] },
    ],
    ...overrides,
  };
}

/** Company Sur's schedule: one area, no holidays, a zone that the short list does not have. */
export function surSchedule(): CompanySchedule {
  return {
    timeZone: 'America/Montevideo',
    holidays: [],
    teams: [{ teamId: 't-logistica', teamName: 'Logística', ranges: [] }],
  };
}
