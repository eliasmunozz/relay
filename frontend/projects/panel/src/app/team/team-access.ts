import { CompanyView, MemberAccess } from '../api/models';

/** What the access dialog holds for one area: the whole area, or some of its sites. */
export interface TeamGrant {
  readonly wholeTeam: boolean;
  readonly siteIds: readonly string[];
}

/** Selection by area id. An area without entry gives no access. */
export type AreaSelection = Readonly<Record<string, TeamGrant>>;

const NO_GRANT: TeamGrant = { wholeTeam: false, siteIds: [] };

export function grantOf(selection: AreaSelection, teamId: string): TeamGrant {
  return selection[teamId] ?? NO_GRANT;
}

/** The dialog's selection from the access the server sent. A whole-area entry wins over site entries. */
export function selectionFromAccess(access: readonly MemberAccess[]): AreaSelection {
  const selection: Record<string, TeamGrant> = {};
  for (const entry of access) {
    const current = selection[entry.teamId] ?? NO_GRANT;
    if (entry.siteId === null) {
      selection[entry.teamId] = { wholeTeam: true, siteIds: [] };
    } else if (!current.wholeTeam && !current.siteIds.includes(entry.siteId)) {
      selection[entry.teamId] = { wholeTeam: false, siteIds: [...current.siteIds, entry.siteId] };
    }
  }
  return selection;
}

/** Checks or unchecks the whole area. Checking it drops the site choices. */
export function setWholeTeam(
  selection: AreaSelection,
  teamId: string,
  checked: boolean,
): AreaSelection {
  if (checked) {
    return { ...selection, [teamId]: { wholeTeam: true, siteIds: [] } };
  }
  return withoutTeam(selection, teamId);
}

/**
 * Checks or unchecks one site of an area. Choosing a site replaces the whole-area entry:
 * the area then keeps only the chosen sites.
 */
export function setSiteAccess(
  selection: AreaSelection,
  teamId: string,
  siteId: string,
  checked: boolean,
): AreaSelection {
  const current = grantOf(selection, teamId);
  const base = current.wholeTeam ? [] : current.siteIds;
  const siteIds = checked
    ? base.includes(siteId)
      ? [...base]
      : [...base, siteId]
    : base.filter((id) => id !== siteId);
  if (siteIds.length === 0) {
    return withoutTeam(selection, teamId);
  }
  return { ...selection, [teamId]: { wholeTeam: false, siteIds } };
}

/**
 * The access array for the PUT body. Only areas and sites that the companies show are sent,
 * in company, area and site order. A whole-area entry has no site.
 */
export function accessFromSelection(
  selection: AreaSelection,
  companies: readonly CompanyView[],
): MemberAccess[] {
  const access: MemberAccess[] = [];
  for (const company of companies) {
    for (const team of company.teams) {
      const grant = selection[team.id];
      if (!grant) {
        continue;
      }
      if (grant.wholeTeam) {
        access.push({ teamId: team.id, siteId: null });
        continue;
      }
      for (const site of company.sites) {
        if (grant.siteIds.includes(site.id)) {
          access.push({ teamId: team.id, siteId: site.id });
        }
      }
    }
  }
  return access;
}

/**
 * Labels for the access tags of an agent in the members table: "Área" for the whole area,
 * "Área · Sitio" for a site. Entries whose area the companies do not show are left out.
 */
export function accessLabels(
  access: readonly MemberAccess[],
  companies: readonly CompanyView[],
): string[] {
  const labels: string[] = [];
  for (const entry of access) {
    const team = companies
      .flatMap((company) => company.teams)
      .find((item) => item.id === entry.teamId);
    if (!team) {
      continue;
    }
    if (entry.siteId === null) {
      labels.push(team.name);
      continue;
    }
    const site = companies
      .flatMap((company) => company.sites)
      .find((item) => item.id === entry.siteId);
    labels.push(site ? `${team.name} · ${site.name}` : team.name);
  }
  return labels;
}

function withoutTeam(selection: AreaSelection, teamId: string): AreaSelection {
  const rest: Record<string, TeamGrant> = {};
  for (const [id, grant] of Object.entries(selection)) {
    if (id !== teamId) {
      rest[id] = grant;
    }
  }
  return rest;
}
