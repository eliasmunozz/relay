import type { RlBadgeTone } from '@relay/shared';
import { CompanyView, SiteView, StructureView } from '../api/models';

/** The company when the organization has exactly one; null when it has several (or none). */
export function singleCompanyOf(structure: StructureView | null): CompanyView | null {
  const companies = structure?.companies ?? [];
  return companies.length === 1 ? companies[0] : null;
}

/** Channel state of a site, as the structure list shows it. */
export function channelStateLabel(site: SiteView): string {
  if (site.channel === null) {
    return 'Sin chat web';
  }
  return site.channel.enabled ? 'Chat web activo' : 'Chat web pausado';
}

/** Badge tone of a site's channel state: active, paused, or none. */
export function channelStateTone(site: SiteView): RlBadgeTone {
  if (site.channel === null) {
    return 'neutral';
  }
  return site.channel.enabled ? 'success' : 'warning';
}

/** "1 sitio", "2 sitios": the count next to a section title. */
export function countLabel(count: number, singular: string, plural: string): string {
  return `${count} ${count === 1 ? singular : plural}`;
}
