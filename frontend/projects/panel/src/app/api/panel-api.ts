import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AnalysisRun,
  Assignee,
  AssistantInput,
  AssistantSettings,
  AssistantTestReply,
  AssistantTestRequest,
  ChannelUpdate,
  ChannelView,
  CompanyView,
  ConversationView,
  CreatedInvitation,
  CompanySchedule,
  CreatedMember,
  HoursRange,
  Holiday,
  InsightCategory,
  InsightCategoryInput,
  InsightReport,
  InsightsStatus,
  InvitationAcceptance,
  InvitationLookup,
  InvitationView,
  ManagedRole,
  MemberAccess,
  MemberView,
  MessageView,
  NamedInput,
  NewHoliday,
  NewInvitation,
  NewMember,
  PanelCredentials,
  PanelSession,
  PasswordChange,
  PasswordResetConfirmation,
  ReportFilter,
  ReportSummary,
  SiteInput,
  SiteView,
  StructureView,
  TeamView,
  TimeZoneView,
} from './models';

const BASE = '/api/panel';
export const SESSION_PATH = `${BASE}/session`;

@Injectable({ providedIn: 'root' })
export class PanelApi {
  private readonly http = inject(HttpClient);

  // Session

  session(): Observable<PanelSession> {
    return this.http.get<PanelSession>(SESSION_PATH);
  }

  login(credentials: PanelCredentials): Observable<PanelSession> {
    return this.http.post<PanelSession>(SESSION_PATH, credentials);
  }

  logout(): Observable<void> {
    return this.http.delete<void>(SESSION_PATH);
  }

  chooseOrganization(organizationId: string): Observable<PanelSession> {
    return this.http.put<PanelSession>(`${SESSION_PATH}/organization`, { organizationId });
  }

  changePassword(change: PasswordChange): Observable<PanelSession> {
    return this.http.put<PanelSession>(`${BASE}/me/password`, change);
  }

  // Password recovery (public)

  requestPasswordReset(email: string): Observable<void> {
    return this.http.post<void>(`${BASE}/password-reset`, { email });
  }

  confirmPasswordReset(confirmation: PasswordResetConfirmation): Observable<void> {
    return this.http.post<void>(`${BASE}/password-reset/confirm`, confirmation);
  }

  // Invitations (public part)

  lookupInvitation(token: string): Observable<InvitationLookup> {
    return this.http.post<InvitationLookup>(`${BASE}/invitations/lookup`, { token });
  }

  acceptInvitation(acceptance: InvitationAcceptance): Observable<void> {
    return this.http.post<void>(`${BASE}/invitations/accept`, acceptance);
  }

  // Team (OWNER and ADMIN)

  listMembers(): Observable<MemberView[]> {
    return this.http.get<MemberView[]>(`${BASE}/members`);
  }

  createMember(member: NewMember): Observable<CreatedMember> {
    return this.http.post<CreatedMember>(`${BASE}/members`, member);
  }

  changeMemberRole(memberId: string, role: ManagedRole): Observable<MemberView> {
    return this.http.put<MemberView>(`${this.memberPath(memberId)}/role`, { role });
  }

  disableMember(memberId: string): Observable<MemberView> {
    return this.http.post<MemberView>(`${this.memberPath(memberId)}/disable`, null);
  }

  enableMember(memberId: string): Observable<MemberView> {
    return this.http.post<MemberView>(`${this.memberPath(memberId)}/enable`, null);
  }

  setTemporaryPassword(memberId: string, password: string): Observable<void> {
    return this.http.put<void>(`${this.memberPath(memberId)}/password`, { password });
  }

  listInvitations(): Observable<InvitationView[]> {
    return this.http.get<InvitationView[]>(`${BASE}/invitations`);
  }

  createInvitation(invitation: NewInvitation): Observable<CreatedInvitation> {
    return this.http.post<CreatedInvitation>(`${BASE}/invitations`, invitation);
  }

  cancelInvitation(invitationId: string): Observable<void> {
    return this.http.delete<void>(`${BASE}/invitations/${encodeURIComponent(invitationId)}`);
  }

  setMemberTeamAccess(memberId: string, access: readonly MemberAccess[]): Observable<MemberView> {
    return this.http.put<MemberView>(`${this.memberPath(memberId)}/team-access`, { access });
  }

  // Structure: companies, sites and areas (OWNER and ADMIN write; everyone reads)

  structure(): Observable<StructureView> {
    return this.http.get<StructureView>(`${BASE}/structure`);
  }

  createCompany(input: NamedInput): Observable<CompanyView> {
    return this.http.post<CompanyView>(`${BASE}/companies`, input);
  }

  renameCompany(companyId: string, input: NamedInput): Observable<CompanyView> {
    return this.http.put<CompanyView>(`${BASE}/companies/${encodeURIComponent(companyId)}`, input);
  }

  deleteCompany(companyId: string): Observable<void> {
    return this.http.delete<void>(`${BASE}/companies/${encodeURIComponent(companyId)}`);
  }

  createSite(companyId: string, input: SiteInput): Observable<SiteView> {
    return this.http.post<SiteView>(
      `${BASE}/companies/${encodeURIComponent(companyId)}/sites`,
      input,
    );
  }

  updateSite(siteId: string, input: SiteInput): Observable<SiteView> {
    return this.http.put<SiteView>(`${BASE}/sites/${encodeURIComponent(siteId)}`, input);
  }

  deleteSite(siteId: string): Observable<void> {
    return this.http.delete<void>(`${BASE}/sites/${encodeURIComponent(siteId)}`);
  }

  createTeam(companyId: string, input: NamedInput): Observable<TeamView> {
    return this.http.post<TeamView>(
      `${BASE}/companies/${encodeURIComponent(companyId)}/teams`,
      input,
    );
  }

  renameTeam(teamId: string, input: NamedInput): Observable<TeamView> {
    return this.http.put<TeamView>(`${BASE}/teams/${encodeURIComponent(teamId)}`, input);
  }

  deleteTeam(teamId: string): Observable<void> {
    return this.http.delete<void>(`${BASE}/teams/${encodeURIComponent(teamId)}`);
  }

  // Schedule: hours per area, holidays and time zone (OWNER and ADMIN)

  schedule(companyId: string): Observable<CompanySchedule> {
    return this.http.get<CompanySchedule>(
      `${BASE}/companies/${encodeURIComponent(companyId)}/schedule`,
    );
  }

  /** Replaces all the ranges of the area; an empty list means the area attends at any time. */
  updateTeamHours(teamId: string, ranges: readonly HoursRange[]): Observable<HoursRange[]> {
    return this.http.put<HoursRange[]>(`${BASE}/teams/${encodeURIComponent(teamId)}/hours`, {
      ranges,
    });
  }

  createHoliday(companyId: string, holiday: NewHoliday): Observable<Holiday> {
    return this.http.post<Holiday>(
      `${BASE}/companies/${encodeURIComponent(companyId)}/holidays`,
      holiday,
    );
  }

  deleteHoliday(holidayId: string): Observable<void> {
    return this.http.delete<void>(`${BASE}/holidays/${encodeURIComponent(holidayId)}`);
  }

  updateTimeZone(companyId: string, timeZone: string): Observable<TimeZoneView> {
    return this.http.put<TimeZoneView>(
      `${BASE}/companies/${encodeURIComponent(companyId)}/time-zone`,
      { timeZone },
    );
  }

  // Assistant (AI in the web chat of a site; OWNER and ADMIN)

  assistant(siteId: string): Observable<AssistantSettings> {
    return this.http.get<AssistantSettings>(this.assistantPath(siteId));
  }

  updateAssistant(siteId: string, input: AssistantInput): Observable<AssistantSettings> {
    return this.http.put<AssistantSettings>(this.assistantPath(siteId), input);
  }

  /** Answers one turn with the unsaved settings; it uses the monthly AI quota. */
  testAssistant(siteId: string, request: AssistantTestRequest): Observable<AssistantTestReply> {
    return this.http.post<AssistantTestReply>(`${this.assistantPath(siteId)}/test`, request);
  }

  // Web chat (channel) of a site

  createChannel(siteId: string): Observable<ChannelView> {
    return this.http.post<ChannelView>(`${BASE}/sites/${encodeURIComponent(siteId)}/channel`, {});
  }

  channel(channelId: string): Observable<ChannelView> {
    return this.http.get<ChannelView>(this.channelPath(channelId));
  }

  updateChannel(channelId: string, update: ChannelUpdate): Observable<ChannelView> {
    return this.http.put<ChannelView>(this.channelPath(channelId), update);
  }

  rotateChannelKey(channelId: string): Observable<ChannelView> {
    return this.http.post<ChannelView>(`${this.channelPath(channelId)}/rotate-key`, null);
  }

  deleteChannel(channelId: string): Observable<void> {
    return this.http.delete<void>(this.channelPath(channelId));
  }

  // Inbox: conversations (any member; the server limits what each one sees)

  conversations(): Observable<ConversationView[]> {
    return this.http.get<ConversationView[]>(`${BASE}/conversations`);
  }

  conversation(conversationId: string): Observable<ConversationView> {
    return this.http.get<ConversationView>(this.conversationPath(conversationId));
  }

  /** All messages, or only the ones after `after` when catching up. */
  messages(conversationId: string, after?: string): Observable<MessageView[]> {
    const params = after ? new HttpParams().set('after', after) : undefined;
    return this.http.get<MessageView[]>(`${this.conversationPath(conversationId)}/messages`, {
      params,
    });
  }

  reply(conversationId: string, body: string): Observable<MessageView> {
    return this.http.post<MessageView>(`${this.conversationPath(conversationId)}/messages`, {
      body,
    });
  }

  markRead(conversationId: string, messageId: string): Observable<void> {
    return this.http.post<void>(`${this.conversationPath(conversationId)}/read`, { messageId });
  }

  // Inbox: queue actions. Each one answers with the updated conversation.

  take(conversationId: string): Observable<ConversationView> {
    return this.http.post<ConversationView>(`${this.conversationPath(conversationId)}/take`, null);
  }

  release(conversationId: string): Observable<ConversationView> {
    return this.http.post<ConversationView>(
      `${this.conversationPath(conversationId)}/release`,
      null,
    );
  }

  close(conversationId: string): Observable<ConversationView> {
    return this.http.post<ConversationView>(`${this.conversationPath(conversationId)}/close`, null);
  }

  /** The members who may hold the conversation, besides its current assignee. */
  assignees(conversationId: string): Observable<Assignee[]> {
    return this.http.get<Assignee[]>(`${this.conversationPath(conversationId)}/assignees`);
  }

  reassign(conversationId: string, memberId: string): Observable<ConversationView> {
    return this.http.post<ConversationView>(`${this.conversationPath(conversationId)}/reassign`, {
      memberId,
    });
  }

  private conversationPath(conversationId: string): string {
    return `${BASE}/conversations/${encodeURIComponent(conversationId)}`;
  }

  private channelPath(channelId: string): string {
    return `${BASE}/channels/${encodeURIComponent(channelId)}`;
  }

  private assistantPath(siteId: string): string {
    return `${BASE}/sites/${encodeURIComponent(siteId)}/assistant`;
  }

  private memberPath(memberId: string): string {
    return `${BASE}/members/${encodeURIComponent(memberId)}`;
  }

  // Insights (OWNER and ADMIN)

  insightCategories(): Observable<InsightCategory[]> {
    return this.http.get<InsightCategory[]>(`${BASE}/insights/categories`);
  }

  createInsightCategory(input: InsightCategoryInput): Observable<InsightCategory> {
    return this.http.post<InsightCategory>(`${BASE}/insights/categories`, input);
  }

  updateInsightCategory(
    categoryId: string,
    input: InsightCategoryInput,
  ): Observable<InsightCategory> {
    return this.http.put<InsightCategory>(
      `${BASE}/insights/categories/${encodeURIComponent(categoryId)}`,
      input,
    );
  }

  deleteInsightCategory(categoryId: string): Observable<void> {
    return this.http.delete<void>(`${BASE}/insights/categories/${encodeURIComponent(categoryId)}`);
  }

  insightsStatus(): Observable<InsightsStatus> {
    return this.http.get<InsightsStatus>(`${BASE}/insights/status`);
  }

  /** Analyzes a batch of pending conversations now. */
  analyzeNow(): Observable<AnalysisRun> {
    return this.http.post<AnalysisRun>(`${BASE}/insights/analyze`, null);
  }

  reportSummary(filter: ReportFilter): Observable<ReportSummary> {
    let params = new HttpParams().set('from', filter.from).set('to', filter.to);
    if (filter.siteId !== null) {
      params = params.set('siteId', filter.siteId);
    }
    if (filter.teamId !== null) {
      params = params.set('teamId', filter.teamId);
    }
    return this.http.get<ReportSummary>(`${BASE}/insights/summary`, { params });
  }

  insightReports(): Observable<InsightReport[]> {
    return this.http.get<InsightReport[]>(`${BASE}/insights/reports`);
  }

  /** Asks the model for a written report of the period; it takes a few seconds. */
  generateReport(filter: ReportFilter): Observable<InsightReport> {
    return this.http.post<InsightReport>(`${BASE}/insights/reports`, filter);
  }
}
