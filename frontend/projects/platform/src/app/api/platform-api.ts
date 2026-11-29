import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AiConnectionTest,
  CreatedInvitation,
  CreatedMember,
  CreatedOrganization,
  InvitationView,
  MemberView,
  NewInvitation,
  NewMember,
  NewOrganization,
  OrganizationAi,
  OrganizationSummary,
  PlatformCredentials,
  PlatformSession,
} from './models';

export const SESSION_PATH = '/api/platform/session';
const ORGANIZATIONS_PATH = '/api/platform/organizations';

@Injectable({ providedIn: 'root' })
export class PlatformApi {
  private readonly http = inject(HttpClient);

  session(): Observable<PlatformSession> {
    return this.http.get<PlatformSession>(SESSION_PATH);
  }

  login(credentials: PlatformCredentials): Observable<PlatformSession> {
    return this.http.post<PlatformSession>(SESSION_PATH, credentials);
  }

  logout(): Observable<void> {
    return this.http.delete<void>(SESSION_PATH);
  }

  listOrganizations(): Observable<OrganizationSummary[]> {
    return this.http.get<OrganizationSummary[]>(ORGANIZATIONS_PATH);
  }

  getOrganization(id: string): Observable<OrganizationSummary> {
    return this.http.get<OrganizationSummary>(this.organizationPath(id));
  }

  createOrganization(organization: NewOrganization): Observable<CreatedOrganization> {
    return this.http.post<CreatedOrganization>(ORGANIZATIONS_PATH, organization);
  }

  suspendOrganization(id: string): Observable<OrganizationSummary> {
    return this.http.post<OrganizationSummary>(this.organizationPath(id, 'suspend'), null);
  }

  reactivateOrganization(id: string): Observable<OrganizationSummary> {
    return this.http.post<OrganizationSummary>(this.organizationPath(id, 'reactivate'), null);
  }

  listMembers(organizationId: string): Observable<MemberView[]> {
    return this.http.get<MemberView[]>(this.organizationPath(organizationId, 'members'));
  }

  createMember(organizationId: string, member: NewMember): Observable<CreatedMember> {
    return this.http.post<CreatedMember>(this.organizationPath(organizationId, 'members'), member);
  }

  setMemberPassword(organizationId: string, memberId: string, password: string): Observable<void> {
    return this.http.put<void>(
      this.organizationPath(organizationId, 'members', memberId, 'password'),
      { password },
    );
  }

  listInvitations(organizationId: string): Observable<InvitationView[]> {
    return this.http.get<InvitationView[]>(this.organizationPath(organizationId, 'invitations'));
  }

  createInvitation(
    organizationId: string,
    invitation: NewInvitation,
  ): Observable<CreatedInvitation> {
    return this.http.post<CreatedInvitation>(
      this.organizationPath(organizationId, 'invitations'),
      invitation,
    );
  }

  revokeInvitation(organizationId: string, invitationId: string): Observable<void> {
    return this.http.delete<void>(
      this.organizationPath(organizationId, 'invitations', invitationId),
    );
  }

  /** Builds `/api/platform/organizations/{id}/...`, encoding every segment. */
  private organizationPath(id: string, ...segments: string[]): string {
    const encoded = [id, ...segments].map((segment) => encodeURIComponent(segment));
    return [ORGANIZATIONS_PATH, ...encoded].join('/');
  }

  organizationAi(id: string): Observable<OrganizationAi> {
    return this.http.get<OrganizationAi>(`${ORGANIZATIONS_PATH}/${id}/ai`);
  }

  updateOrganizationAi(
    id: string,
    settings: { enabled: boolean; monthlyTokenLimit: number },
  ): Observable<OrganizationAi> {
    return this.http.put<OrganizationAi>(`${ORGANIZATIONS_PATH}/${id}/ai`, settings);
  }

  testOrganizationAi(id: string): Observable<AiConnectionTest> {
    return this.http.post<AiConnectionTest>(`${ORGANIZATIONS_PATH}/${id}/ai/test`, {});
  }
}
