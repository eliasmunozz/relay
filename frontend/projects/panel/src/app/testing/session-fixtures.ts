import { PanelSession, Role, SessionStep } from '../api/models';

/** A session payload as the server sends it, for the given step. */
export function panelSession(
  step: SessionStep,
  options: { role?: Role; organizations?: number } = {},
): PanelSession {
  const role = options.role ?? 'OWNER';
  const names = ['Empresa Norte', 'Tienda Sur'];
  const count = options.organizations ?? 1;
  const organizations =
    step === 'CHANGE_PASSWORD'
      ? []
      : names.slice(0, count).map((name, index) => ({ id: `org-${index + 1}`, name, role }));
  return {
    step,
    user: { id: 'user-ana', name: 'Ana Pérez', email: 'ana@relay.test' },
    organizations,
    current:
      step === 'READY'
        ? {
            organizationId: 'org-1',
            organizationName: 'Empresa Norte',
            memberId: 'member-ana',
            role,
          }
        : null,
  };
}
