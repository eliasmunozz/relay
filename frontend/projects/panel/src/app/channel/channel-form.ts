import { ChannelUpdate, FieldMode, TeamView } from '../api/models';

export const WELCOME_MAX_LENGTH = 500;

export const FIELD_MODES: readonly FieldMode[] = ['REQUIRED', 'OPTIONAL', 'HIDDEN'];

export const FIELD_MODE_LABELS: Readonly<Record<FieldMode, string>> = {
  REQUIRED: 'Obligatorio',
  OPTIONAL: 'Opcional',
  HIDDEN: 'No pedir',
};

/** What the channel form holds. The origins are the raw text of the textarea, one per line. */
export interface ChannelDraft {
  readonly name: string;
  readonly welcomeMessage: string;
  readonly nameField: FieldMode;
  readonly emailField: FieldMode;
  readonly rutField: FieldMode;
  readonly allowedOrigins: string;
  readonly enabled: boolean;
  /** Offered areas, in the order the visitor sees them. */
  readonly teamIds: readonly string[];
}

/** One origin per line: each line trimmed, empty lines dropped. */
export function parseOrigins(text: string): string[] {
  return text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0);
}

/** Builds the PUT body of a channel from the form. Offered areas keep their order. */
export function buildChannelUpdate(draft: ChannelDraft): ChannelUpdate {
  return {
    name: draft.name.trim(),
    welcomeMessage: draft.welcomeMessage.trim(),
    nameField: draft.nameField,
    emailField: draft.emailField,
    rutField: draft.rutField,
    allowedOrigins: parseOrigins(draft.allowedOrigins),
    enabled: draft.enabled,
    teamIds: [...draft.teamIds],
  };
}

/** Checks an area in (added at the end of the offer) or out (removed from it). */
export function toggleTeam(teamIds: readonly string[], teamId: string, checked: boolean): string[] {
  if (checked) {
    return teamIds.includes(teamId) ? [...teamIds] : [...teamIds, teamId];
  }
  return teamIds.filter((id) => id !== teamId);
}

/** Moves a checked area one place up (-1) or down (+1) in the offer. Out of range moves do nothing. */
export function moveTeam(teamIds: readonly string[], teamId: string, step: -1 | 1): string[] {
  const index = teamIds.indexOf(teamId);
  const target = index + step;
  if (index < 0 || target < 0 || target >= teamIds.length) {
    return [...teamIds];
  }
  const moved = [...teamIds];
  moved[index] = teamIds[target];
  moved[target] = teamId;
  return moved;
}

/** An area in the form: offered ones first in offer order (position >= 0), then the rest by name. */
export interface AreaRow {
  readonly team: TeamView;
  /** Index in the offer, or -1 when the area is not offered. */
  readonly position: number;
}

export function areaRows(teams: readonly TeamView[], teamIds: readonly string[]): AreaRow[] {
  const byId = new Map(teams.map((team) => [team.id, team]));
  const offered: AreaRow[] = [];
  for (const [position, id] of teamIds.entries()) {
    const team = byId.get(id);
    if (team) {
      offered.push({ team, position });
    }
  }
  const rest = teams
    .filter((team) => !teamIds.includes(team.id))
    .map((team) => ({ team, position: -1 }));
  return [...offered, ...rest];
}
