import { describe, expect, it } from 'vitest';
import {
  areaRows,
  buildChannelUpdate,
  moveTeam,
  parseOrigins,
  toggleTeam,
  ChannelDraft,
} from './channel-form';

const draft: ChannelDraft = {
  name: '  Tienda Norte  ',
  welcomeMessage: ' Hola ',
  nameField: 'HIDDEN',
  emailField: 'REQUIRED',
  rutField: 'OPTIONAL',
  allowedOrigins: '',
  enabled: false,
  teamIds: ['t-soporte', 't-ventas'],
};

describe('channel form', () => {
  it('splits origins by line, trims them and drops empty lines', () => {
    expect(parseOrigins('  https://tienda.cl \r\n\r\n https://shop.cl\n   \n')).toEqual([
      'https://tienda.cl',
      'https://shop.cl',
    ]);
    expect(parseOrigins('')).toEqual([]);
  });

  it('builds the PUT body with the offered areas in their order', () => {
    const body = buildChannelUpdate({
      ...draft,
      allowedOrigins: 'https://tienda.cl\n\nhttps://shop.cl ',
    });

    expect(body).toEqual({
      name: 'Tienda Norte',
      welcomeMessage: 'Hola',
      nameField: 'HIDDEN',
      emailField: 'REQUIRED',
      rutField: 'OPTIONAL',
      allowedOrigins: ['https://tienda.cl', 'https://shop.cl'],
      enabled: false,
      teamIds: ['t-soporte', 't-ventas'],
    });
  });

  it('adds a checked area at the end of the offer and never twice', () => {
    expect(toggleTeam(['t-ventas'], 't-soporte', true)).toEqual(['t-ventas', 't-soporte']);
    expect(toggleTeam(['t-ventas'], 't-ventas', true)).toEqual(['t-ventas']);
    expect(toggleTeam(['t-ventas', 't-soporte'], 't-ventas', false)).toEqual(['t-soporte']);
  });

  it('swaps a checked area with its neighbour and ignores moves past the ends', () => {
    expect(moveTeam(['t-a', 't-b', 't-c'], 't-b', -1)).toEqual(['t-b', 't-a', 't-c']);
    expect(moveTeam(['t-a', 't-b', 't-c'], 't-b', 1)).toEqual(['t-a', 't-c', 't-b']);
    expect(moveTeam(['t-a', 't-b'], 't-a', -1)).toEqual(['t-a', 't-b']);
    expect(moveTeam(['t-a', 't-b'], 't-b', 1)).toEqual(['t-a', 't-b']);
  });

  it('lists the offered areas first, in offer order, then the rest', () => {
    const teams = [
      { id: 't-cobranza', name: 'Cobranza' },
      { id: 't-soporte', name: 'Soporte' },
      { id: 't-ventas', name: 'Ventas' },
    ];

    expect(areaRows(teams, ['t-ventas', 't-soporte'])).toEqual([
      { team: teams[2], position: 0 },
      { team: teams[1], position: 1 },
      { team: teams[0], position: -1 },
    ]);
  });
});
