import { ChannelView, CompanyView, StructureView } from '../api/models';

/** One company with two sites (one with a web chat) and two areas. */
export function oneCompanyStructure(): StructureView {
  return { companies: [norteCompany()] };
}

/** Two companies: the first as in oneCompanyStructure, plus a second one with one site and one area. */
export function twoCompanyStructure(): StructureView {
  return {
    companies: [
      norteCompany(),
      {
        id: 'co-sur',
        name: 'Empresa Sur',
        sites: [{ id: 'site-sur', name: 'Tienda Sur', url: null, channel: null }],
        teams: [{ id: 't-logistica', name: 'Logística' }],
      },
    ],
  };
}

export function norteCompany(): CompanyView {
  return {
    id: 'co-norte',
    name: 'Empresa Norte',
    sites: [
      {
        id: 'site-norte',
        name: 'Tienda Norte',
        url: 'https://tienda.cl',
        channel: { id: 'ch-1', name: 'Tienda Norte', enabled: true },
      },
      { id: 'site-outlet', name: 'Outlet Norte', url: null, channel: null },
    ],
    teams: [
      { id: 't-ventas', name: 'Ventas' },
      { id: 't-soporte', name: 'Soporte' },
    ],
  };
}

/** The web chat of Tienda Norte, as the channel endpoints answer it. */
export function norteChannel(overrides: Partial<ChannelView> = {}): ChannelView {
  return {
    id: 'ch-1',
    siteId: 'site-norte',
    companyId: 'co-norte',
    name: 'Tienda Norte',
    publicKey: 'pk_test_1',
    welcomeMessage: 'Hola, ¿con quién quieres hablar?',
    nameField: 'OPTIONAL',
    emailField: 'REQUIRED',
    rutField: 'OPTIONAL',
    allowedOrigins: ['https://tienda.cl'],
    enabled: true,
    teamIds: [],
    snippet:
      '<script src="https://widget.relay.test/widget.js" data-channel="pk_test_1" async></script>',
    ...overrides,
  };
}
