import { describe, expect, it } from 'vitest';
import { CompanyView, MemberAccess } from '../api/models';
import {
  accessFromSelection,
  accessLabels,
  grantOf,
  selectionFromAccess,
  setSiteAccess,
  setWholeTeam,
} from './team-access';

const companies: CompanyView[] = [
  {
    id: 'co-norte',
    name: 'Empresa Norte',
    sites: [
      { id: 'site-a', name: 'Tienda A', url: null, channel: null },
      { id: 'site-b', name: 'Tienda B', url: null, channel: null },
    ],
    teams: [
      { id: 't-ventas', name: 'Ventas' },
      { id: 't-soporte', name: 'Soporte' },
    ],
  },
  {
    id: 'co-sur',
    name: 'Empresa Sur',
    sites: [{ id: 'site-sur', name: 'Tienda Sur', url: null, channel: null }],
    teams: [{ id: 't-logistica', name: 'Logística' }],
  },
];

describe('team access conversion', () => {
  it('reads a whole-area entry as the whole area, which wins over site entries', () => {
    const access: MemberAccess[] = [
      { teamId: 't-ventas', siteId: 'site-a' },
      { teamId: 't-ventas', siteId: null },
    ];

    expect(grantOf(selectionFromAccess(access), 't-ventas')).toEqual({
      wholeTeam: true,
      siteIds: [],
    });
  });

  it('reads site entries as the chosen sites of their area', () => {
    const selection = selectionFromAccess([
      { teamId: 't-soporte', siteId: 'site-b' },
      { teamId: 't-soporte', siteId: 'site-a' },
    ]);

    expect(grantOf(selection, 't-soporte')).toEqual({
      wholeTeam: false,
      siteIds: ['site-b', 'site-a'],
    });
    expect(grantOf(selection, 't-ventas')).toEqual({ wholeTeam: false, siteIds: [] });
  });

  it('choosing a site replaces the whole-area entry', () => {
    const whole = setWholeTeam({}, 't-ventas', true);

    const selection = setSiteAccess(whole, 't-ventas', 'site-b', true);

    expect(grantOf(selection, 't-ventas')).toEqual({ wholeTeam: false, siteIds: ['site-b'] });
  });

  it('removes an area when its last site is unchecked or the whole area is unchecked', () => {
    const one = setSiteAccess({}, 't-ventas', 'site-a', true);

    expect(setSiteAccess(one, 't-ventas', 'site-a', false)).toEqual({});
    expect(setWholeTeam(setWholeTeam({}, 't-ventas', true), 't-ventas', false)).toEqual({});
  });

  it('builds the access array in company, area and site order with null for the whole area', () => {
    let selection = setWholeTeam({}, 't-logistica', true);
    selection = setSiteAccess(selection, 't-soporte', 'site-b', true);
    selection = setSiteAccess(selection, 't-soporte', 'site-a', true);
    selection = setSiteAccess(selection, 't-ventas', 'site-b', true);

    expect(accessFromSelection(selection, companies)).toEqual([
      { teamId: 't-ventas', siteId: 'site-b' },
      { teamId: 't-soporte', siteId: 'site-a' },
      { teamId: 't-soporte', siteId: 'site-b' },
      { teamId: 't-logistica', siteId: null },
    ]);
  });

  it('leaves out areas and sites that the companies do not show', () => {
    const selection = {
      't-desconocida': { wholeTeam: true, siteIds: [] },
      't-ventas': { wholeTeam: false, siteIds: ['site-fuera', 'site-a'] },
    };

    expect(accessFromSelection(selection, companies)).toEqual([
      { teamId: 't-ventas', siteId: 'site-a' },
    ]);
  });

  it('keeps an agent access through a round trip', () => {
    const access: MemberAccess[] = [
      { teamId: 't-ventas', siteId: null },
      { teamId: 't-soporte', siteId: 'site-a' },
      { teamId: 't-soporte', siteId: 'site-b' },
    ];

    expect(accessFromSelection(selectionFromAccess(access), companies)).toEqual(access);
  });

  it('names the access tags by area, with the site when the entry has one', () => {
    const labels = accessLabels(
      [
        { teamId: 't-ventas', siteId: null },
        { teamId: 't-soporte', siteId: 'site-b' },
        { teamId: 't-cerrada', siteId: null },
      ],
      companies,
    );

    expect(labels).toEqual(['Ventas', 'Soporte · Tienda B']);
  });
});
