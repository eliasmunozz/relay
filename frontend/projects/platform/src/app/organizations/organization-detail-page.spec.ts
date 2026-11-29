import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { InvitationView, MemberView, OrganizationSummary } from '../api/models';
import { OrganizationDetailPage } from './organization-detail-page';

const ORG_ID = 'org-1';
const BASE = `/api/platform/organizations/${ORG_ID}`;

const ORGANIZATION: OrganizationSummary = {
  id: ORG_ID,
  name: 'Tienda Norte',
  slug: 'tienda-norte',
  status: 'ACTIVE',
  createdAt: '2026-10-01T10:00:00Z',
};

const OWNER: MemberView = {
  id: 'mem-1',
  userId: 'user-1',
  name: 'Ana Pérez',
  email: 'ana@tienda.test',
  role: 'OWNER',
  status: 'ACTIVE',
  createdAt: '2026-10-01T10:00:00Z',
  teamAccess: [],
};

const AGENT: MemberView = {
  id: 'mem-2',
  userId: 'user-2',
  name: 'Luis Soto',
  email: 'luis@tienda.test',
  role: 'AGENT',
  status: 'DISABLED',
  createdAt: '2026-10-02T10:00:00Z',
  teamAccess: [],
};

const INVITATION: InvitationView = {
  id: 'inv-1',
  email: 'sara@tienda.test',
  role: 'ADMIN',
  expiresAt: '2026-10-24T10:00:00Z',
  createdAt: '2026-10-17T10:00:00Z',
};

describe('OrganizationDetailPage', () => {
  let fixture: ComponentFixture<OrganizationDetailPage>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [OrganizationDetailPage],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    fixture = TestBed.createComponent(OrganizationDetailPage);
    http = TestBed.inject(HttpTestingController);
    element = fixture.nativeElement as HTMLElement;
    fixture.componentRef.setInput('id', ORG_ID);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  /** Dialogs render in the CDK overlay, outside the fixture. */
  function overlay(): HTMLElement {
    return document.querySelector('.cdk-overlay-container') as HTMLElement;
  }

  /** Answers the requests the page makes when it opens (the AI section loads once the page shows). */
  function flushPage(members: MemberView[], invitations: InvitationView[] = []): void {
    http.expectOne(BASE).flush(ORGANIZATION);
    http.expectOne(`${BASE}/members`).flush(members);
    http.expectOne(`${BASE}/invitations`).flush(invitations);
    fixture.detectChanges();
    for (const request of http.match(`${BASE}/ai`)) {
      request.flush({
        configured: true,
        enabled: false,
        monthlyTokenLimit: 2000000,
        usedThisMonth: 0,
        available: false,
      });
    }
    fixture.detectChanges();
  }

  it('loads the organization, its members and its pending invitations', () => {
    flushPage([OWNER, AGENT], [INVITATION]);

    expect(element.querySelector('h1')?.textContent).toContain('Tienda Norte');
    expect(element.textContent).toContain('tienda-norte');

    const memberRows = element.querySelectorAll(
      'rl-section[aria-labelledby="members-title"] tbody tr',
    );
    expect(memberRows.length).toBe(2);
    expect(memberRows[0]?.textContent).toContain('Ana Pérez');
    expect(memberRows[0]?.textContent).toContain('Propietario');
    expect(memberRows[0]?.textContent).toContain('Activo');
    expect(memberRows[1]?.textContent).toContain('Luis Soto');
    expect(memberRows[1]?.textContent).toContain('Ejecutivo');
    expect(memberRows[1]?.textContent).toContain('Desactivado');

    expect(
      element.querySelector('rl-section[aria-labelledby="invitations-title"] tbody')?.textContent,
    ).toContain('sara@tienda.test');
  });

  it('sets a temporary password for a member from the row action', () => {
    flushPage([OWNER, AGENT]);

    const rowButtons = element.querySelectorAll<HTMLButtonElement>('tbody tr button');
    rowButtons[1]?.click();
    fixture.detectChanges();

    const input = overlay().querySelector<HTMLInputElement>('#member-temp-password');
    expect(input).not.toBeNull();
    input!.value = 'clave-temporal-1';
    input!.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    overlay().querySelector<HTMLButtonElement>('button[type="submit"]')?.click();
    fixture.detectChanges();

    const request = http.expectOne({ method: 'PUT', url: `${BASE}/members/mem-2/password` });
    expect(request.request.body).toStrictEqual({ password: 'clave-temporal-1' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();

    expect(overlay().querySelector('#member-temp-password')).toBeNull();
    expect(element.querySelector('rl-alert[data-tone="success"]')?.textContent).toContain(
      'Listo. La persona deberá cambiarla al entrar.',
    );
  });
});
