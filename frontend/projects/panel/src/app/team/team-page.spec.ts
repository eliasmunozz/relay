import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { InvitationView, MemberView, StructureView } from '../api/models';
import { PanelApi } from '../api/panel-api';
import { SessionState } from '../api/session-state';
import { panelSession } from '../testing/session-fixtures';
import { TeamPage } from './team-page';

const ANA: MemberView = {
  id: 'member-ana',
  userId: 'user-ana',
  name: 'Ana Pérez',
  email: 'ana@relay.test',
  role: 'OWNER',
  status: 'ACTIVE',
  createdAt: '2026-10-01T10:00:00Z',
  teamAccess: [],
};
const LUIS: MemberView = {
  id: 'member-luis',
  userId: 'user-luis',
  name: 'Luis Soto',
  email: 'luis@relay.test',
  role: 'AGENT',
  status: 'ACTIVE',
  createdAt: '2026-10-02T10:00:00Z',
  teamAccess: [{ teamId: 't-ventas', siteId: null }],
};
const CARMEN: MemberView = {
  id: 'member-carmen',
  userId: 'user-carmen',
  name: 'Carmen Ruiz',
  email: 'carmen@relay.test',
  role: 'ADMIN',
  status: 'DISABLED',
  createdAt: '2026-10-03T10:00:00Z',
  teamAccess: [],
};
const STRUCTURE: StructureView = {
  companies: [
    {
      id: 'co-norte',
      name: 'Empresa Norte',
      sites: [{ id: 'site-a', name: 'Tienda A', url: null, channel: null }],
      teams: [{ id: 't-ventas', name: 'Ventas' }],
    },
  ],
};
const INVITATION: InvitationView = {
  id: 'inv-1',
  email: 'nueva@relay.test',
  role: 'AGENT',
  expiresAt: '2026-10-25T10:00:00Z',
  createdAt: '2026-10-18T10:00:00Z',
};

class FakePanelApi {
  listMembers = vi.fn(() => of<MemberView[]>([ANA, LUIS, CARMEN]));
  listInvitations = vi.fn(() => of<InvitationView[]>([INVITATION]));
  structure = vi.fn(() => of(STRUCTURE));
  disableMember = vi.fn((id: string) => of({ ...LUIS, id, status: 'DISABLED' as const }));
  enableMember = vi.fn((id: string) => of({ ...CARMEN, id, status: 'ACTIVE' as const }));
  changeMemberRole = vi.fn((id: string) => of({ ...LUIS, id }));
  cancelInvitation = vi.fn(() => of(undefined));
}

describe('TeamPage', () => {
  let api: FakePanelApi;

  beforeEach(() => {
    api = new FakePanelApi();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: PanelApi, useValue: api }],
    });
    TestBed.inject(SessionState).setSession(panelSession('READY', { role: 'OWNER' }));
  });

  function render(): ComponentFixture<TeamPage> {
    const fixture = TestBed.createComponent(TeamPage);
    fixture.detectChanges();
    return fixture;
  }

  /** The member rows: the first table of the page. */
  function memberRows(fixture: ComponentFixture<TeamPage>): HTMLTableRowElement[] {
    const table = fixture.nativeElement.querySelector('table') as HTMLTableElement;
    return Array.from(table.querySelectorAll<HTMLTableRowElement>('tbody tr'));
  }

  /** Menus and dialogs render in the CDK overlay, outside the fixture. */
  function overlay(): HTMLElement {
    return document.querySelector('.cdk-overlay-container') as HTMLElement;
  }

  function openActions(fixture: ComponentFixture<TeamPage>, name: string): void {
    const trigger = fixture.nativeElement.querySelector(
      `button[aria-label="Acciones de ${name}"]`,
    ) as HTMLButtonElement;
    trigger.click();
    fixture.detectChanges();
  }

  function menuItemTexts(): string[] {
    return Array.from(overlay().querySelectorAll('[role="menuitem"]'), (item) =>
      item.textContent?.trim(),
    );
  }

  it('lists each member with the role, areas and status', () => {
    const fixture = render();

    const [ana, luis, carmen] = memberRows(fixture);
    expect(ana.querySelector('.rl-muted')?.textContent).toContain('(tú)');
    expect(ana.textContent).toContain('Todas las áreas');
    expect(luis.querySelector<HTMLSelectElement>('select')?.value).toBe('AGENT');
    expect(luis.querySelector('rl-tag')?.textContent?.trim()).toBe('Ventas');
    expect(carmen.querySelector('rl-badge')?.textContent?.trim()).toBe('Desactivado');
    expect(carmen.classList).toContain('is-disabled');
  });

  it('offers only the actions the actor may take on each member', () => {
    const fixture = render();

    openActions(fixture, 'Luis Soto');
    expect(menuItemTexts()).toEqual(['Editar áreas', 'Asignar contraseña temporal', 'Desactivar']);
    overlay()
      .querySelector<HTMLElement>('[role="menu"]')
      ?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    fixture.detectChanges();

    openActions(fixture, 'Carmen Ruiz');
    expect(menuItemTexts()).toEqual(['Asignar contraseña temporal', 'Reactivar']);
  });

  it('asks for confirmation before disabling a member', () => {
    const fixture = render();

    openActions(fixture, 'Luis Soto');
    overlay().querySelectorAll<HTMLButtonElement>('[role="menuitem"]')[2].click();
    fixture.detectChanges();

    const confirm = overlay().querySelector<HTMLButtonElement>('[data-confirm]');
    expect(confirm?.textContent?.trim()).toBe('Desactivar');
    expect(api.disableMember).not.toHaveBeenCalled();

    confirm?.click();
    fixture.detectChanges();

    expect(api.disableMember).toHaveBeenCalledWith('member-luis');
    expect(fixture.nativeElement.querySelector('rl-alert')?.textContent).toContain(
      'Desactivamos a Luis Soto.',
    );
  });

  it('filters the members by name or email', () => {
    const fixture = render();
    const search = fixture.nativeElement.querySelector('input[type="search"]') as HTMLInputElement;

    search.value = 'LUIS@';
    search.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(memberRows(fixture).map((row) => row.textContent)).toEqual([
      expect.stringContaining('Luis Soto'),
    ]);

    search.value = 'zzz';
    search.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.rl-grid-empty')?.textContent?.trim()).toBe(
      'No hay personas que coincidan con la búsqueda.',
    );
  });
});
