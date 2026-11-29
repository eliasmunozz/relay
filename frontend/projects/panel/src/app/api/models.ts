export type Role = 'OWNER' | 'ADMIN' | 'AGENT';

/** Roles that an OWNER or an ADMIN can give to a member or an invitation. */
export type ManagedRole = 'ADMIN' | 'AGENT';

export type SessionStep = 'CHANGE_PASSWORD' | 'CHOOSE_ORGANIZATION' | 'NO_ORGANIZATION' | 'READY';

export type MemberStatus = 'ACTIVE' | 'DISABLED';

export interface SessionUser {
  readonly id: string;
  readonly name: string;
  readonly email: string;
}

export interface OrganizationMembership {
  readonly id: string;
  readonly name: string;
  readonly role: Role;
}

export interface CurrentOrganization {
  readonly organizationId: string;
  readonly organizationName: string;
  readonly memberId: string;
  readonly role: Role;
}

export interface PanelSession {
  readonly step: SessionStep;
  readonly user: SessionUser;
  /** Empty while the password must change. */
  readonly organizations: readonly OrganizationMembership[];
  /** Set only when the step is READY. */
  readonly current: CurrentOrganization | null;
}

export interface PanelCredentials {
  readonly email: string;
  readonly password: string;
}

export interface PasswordChange {
  /** Required except while the step is CHANGE_PASSWORD. */
  readonly currentPassword?: string;
  readonly newPassword: string;
}

export interface PasswordResetConfirmation {
  readonly token: string;
  readonly newPassword: string;
}

export interface InvitationLookup {
  readonly organizationName: string;
  readonly email: string;
  readonly role: Role;
  /** True when the email already has an account: the person accepts with their current password. */
  readonly existingUser: boolean;
}

export interface InvitationAcceptance {
  readonly token: string;
  /** Only for new users. */
  readonly name?: string;
  readonly password: string;
}

export interface MemberAccess {
  readonly teamId: string;
  readonly siteId: string | null;
}

export interface MemberView {
  readonly id: string;
  readonly userId: string;
  readonly name: string;
  readonly email: string;
  readonly role: Role;
  readonly status: MemberStatus;
  readonly createdAt: string;
  readonly teamAccess: readonly MemberAccess[];
}

export interface InvitationView {
  readonly id: string;
  readonly email: string;
  readonly role: Role;
  readonly expiresAt: string;
  readonly createdAt: string;
}

export interface NewMember {
  readonly name: string;
  readonly email: string;
  readonly role: ManagedRole;
  readonly password: string;
}

export interface CreatedMember {
  readonly member: MemberView;
  readonly existingUser: boolean;
}

export interface NewInvitation {
  readonly email: string;
  readonly role: ManagedRole;
}

export interface CreatedInvitation {
  readonly invitation: InvitationView;
  readonly link: string;
}

export type FieldMode = 'REQUIRED' | 'OPTIONAL' | 'HIDDEN';

export interface ChannelSummary {
  readonly id: string;
  readonly name: string;
  readonly enabled: boolean;
}

export interface TeamView {
  readonly id: string;
  readonly name: string;
}

export interface SiteView {
  readonly id: string;
  readonly name: string;
  readonly url: string | null;
  /** Null for agents, and for sites without a web chat. */
  readonly channel: ChannelSummary | null;
}

export interface CompanyView {
  readonly id: string;
  readonly name: string;
  readonly sites: readonly SiteView[];
  readonly teams: readonly TeamView[];
}

export interface StructureView {
  readonly companies: readonly CompanyView[];
}

export interface ChannelView {
  readonly id: string;
  readonly siteId: string;
  readonly companyId: string;
  readonly name: string;
  readonly publicKey: string;
  readonly welcomeMessage: string;
  readonly nameField: FieldMode;
  readonly emailField: FieldMode;
  readonly rutField: FieldMode;
  /** Origins such as "https://tienda.cl". */
  readonly allowedOrigins: readonly string[];
  readonly enabled: boolean;
  /** Offered areas, in the order the visitor sees them. */
  readonly teamIds: readonly string[];
  readonly snippet: string;
}

export interface NamedInput {
  readonly name: string;
}

export interface SiteInput {
  readonly name: string;
  /** Null clears the address. */
  readonly url: string | null;
}

export interface ChannelUpdate {
  readonly name: string;
  readonly welcomeMessage: string;
  readonly nameField: FieldMode;
  readonly emailField: FieldMode;
  readonly rutField: FieldMode;
  readonly allowedOrigins: readonly string[];
  readonly enabled: boolean;
  readonly teamIds: readonly string[];
}

export interface TeamAccessUpdate {
  readonly access: readonly MemberAccess[];
}

// Schedule: hours per area, holidays and time zone of each company (OWNER and ADMIN)

/** One range of an area's hours. `weekday` is ISO: 1 = lunes … 7 = domingo. Times are local to the company. */
export interface HoursRange {
  readonly weekday: number;
  /** "HH:mm" when sent; the server answers "HH:mm:ss". */
  readonly opens: string;
  readonly closes: string;
}

export interface Holiday {
  readonly id: string;
  /** "YYYY-MM-DD". */
  readonly day: string;
  readonly name: string;
}

export interface TeamHours {
  readonly teamId: string;
  readonly teamName: string;
  /** Empty: the area attends at any time. */
  readonly ranges: readonly HoursRange[];
}

export interface CompanySchedule {
  /** IANA name, such as "America/Santiago". */
  readonly timeZone: string;
  readonly holidays: readonly Holiday[];
  /** Sorted by name. */
  readonly teams: readonly TeamHours[];
}

export interface NewHoliday {
  readonly day: string;
  readonly name: string;
}

export interface TimeZoneView {
  readonly timeZone: string;
}

// Inbox: conversations of the web chat

/**
 * Only open conversations reach the panel: WAITING, AI and ASSIGNED. CLOSED ones arrive as removals. AI
 * is attended by the site's assistant until a member takes or answers it.
 */
export type ConversationStatus = 'WAITING' | 'AI' | 'ASSIGNED' | 'CLOSED';

export type SenderType = 'CONTACT' | 'MEMBER' | 'AI' | 'SYSTEM';

export interface ContactView {
  readonly id: string;
  readonly name: string | null;
  readonly email: string | null;
  readonly rut: string | null;
}

export interface MessageView {
  readonly id: string;
  readonly conversationId: string;
  readonly senderType: SenderType;
  readonly senderMemberId: string | null;
  /** The member's name, the contact's for CONTACT messages, the assistant's name for AI ones. */
  readonly senderName: string | null;
  /** Plain text. Visitor text is untrusted: render it with interpolation only. */
  readonly body: string;
  readonly createdAt: string;
}

export interface ConversationView {
  readonly id: string;
  readonly channelId: string;
  readonly siteId: string;
  readonly teamId: string;
  readonly status: ConversationStatus;
  readonly assignedMemberId: string | null;
  readonly assignedMemberName: string | null;
  readonly contact: ContactView;
  readonly lastMessage: MessageView | null;
  /** Contact messages after the members' read pointer. */
  readonly unread: number;
  readonly lastMessageAt: string;
  readonly createdAt: string;
  readonly closedAt: string | null;
}

/** A member who may take a conversation: the reassign dialog lists them. */
export interface Assignee {
  readonly memberId: string;
  readonly name: string;
  readonly role: Role;
}

/**
 * What the member's own queue receives. The server decides per member: 'message' and 'conversation' carry the
 * conversation they may see; 'gone' only says it left their list (taken by a colleague, closed, reassigned).
 */
export interface ConversationEvent {
  readonly type: 'message' | 'conversation' | 'gone';
  readonly conversationId: string;
  readonly message: MessageView | null;
  readonly conversation: ConversationView | null;
}

/** RFC 9457 error body. `errors` maps field names to Spanish messages. */
export interface ProblemDetail {
  readonly title?: string;
  readonly detail?: string;
  readonly errors?: Readonly<Record<string, string>>;
}

// Insights (conversation analysis and reports; OWNER and ADMIN)

export interface InsightCategory {
  readonly id: string;
  readonly name: string;
  readonly description: string | null;
}

export interface InsightCategoryInput {
  readonly name: string;
  readonly description: string | null;
}

/** Why AI is not available: no API key on the server, off for the organization, or out of monthly tokens. */
export type AiUnavailableReason = 'NOT_CONFIGURED' | 'DISABLED' | 'LIMIT_REACHED';

export interface InsightsStatus {
  readonly aiAvailable: boolean;
  readonly aiReason: AiUnavailableReason | null;
  /** Closed conversations still waiting for their analysis. */
  readonly pending: number;
}

export interface AnalysisRun {
  readonly analyzed: number;
  readonly failed: number;
  readonly pending: number;
  /** True when AI became unavailable midway. */
  readonly stopped: boolean;
}

/** Dates are ISO local dates (yyyy-mm-dd); null site or team means all of them. */
export interface ReportFilter {
  readonly from: string;
  readonly to: string;
  readonly siteId: string | null;
  readonly teamId: string | null;
}

export interface ReportCount {
  /** Category or team id, or the sentiment / kind code; null for free topics and products. */
  readonly key: string | null;
  readonly label: string;
  readonly count: number;
}

export interface ReportWeek {
  /** Monday of the week. */
  readonly start: string;
  readonly conversations: number;
}

export interface ReportSummary {
  readonly from: string;
  readonly to: string;
  readonly conversations: number;
  readonly closed: number;
  readonly analyzed: number;
  readonly resolved: number;
  /** Median minutes to the first answer; null when nothing was answered. */
  readonly firstResponseMinutes: number | null;
  readonly categories: readonly ReportCount[];
  readonly weeks: readonly ReportWeek[];
  readonly topics: readonly ReportCount[];
  readonly products: readonly ReportCount[];
  /** Always POSITIVE, NEUTRAL, NEGATIVE in that order. */
  readonly sentiment: readonly ReportCount[];
  /** Always QUESTION, COMPLAINT, PURCHASE, OTHER in that order. */
  readonly kinds: readonly ReportCount[];
  readonly teams: readonly ReportCount[];
}

export interface ReportFinding {
  readonly title: string;
  readonly detail: string;
}

/** A report the model wrote; every text is model output, shown as plain text only. */
export interface InsightReport {
  readonly id: string;
  readonly from: string;
  readonly to: string;
  readonly scopeLabel: string;
  readonly conversations: number;
  readonly analyzed: number;
  readonly headline: string;
  readonly findings: readonly ReportFinding[];
  readonly recommendations: readonly string[];
  readonly createdBy: string | null;
  readonly createdAt: string;
}

// Assistant (AI in the web chat of a site; OWNER and ADMIN)

/** When the assistant attends: always, only outside the hours of the area, or outside hours or with nobody connected. */
export type AssistantMode = 'ALWAYS' | 'OUTSIDE_HOURS' | 'NO_AGENTS';

export interface AssistantSettings {
  readonly siteId: string;
  readonly enabled: boolean;
  readonly name: string;
  readonly instructions: string;
  readonly knowledge: string;
  /** Areas it attends, as offered by the site's web chat. Empty: every offered area. */
  readonly teamIds: readonly string[];
  readonly mode: AssistantMode;
  readonly maxReplies: number;
  readonly aiAvailable: boolean;
  readonly aiReason: AiUnavailableReason | null;
}

/** The settings to save: AssistantSettings without the site and the AI state. */
export interface AssistantInput {
  readonly enabled: boolean;
  readonly name: string;
  readonly instructions: string;
  readonly knowledge: string;
  readonly teamIds: readonly string[];
  readonly mode: AssistantMode;
  readonly maxReplies: number;
}

/** One turn of a test conversation, oldest first. */
export interface AssistantTestMessage {
  readonly role: 'CONTACT' | 'AI';
  readonly text: string;
}

/** A test with the unsaved form: the owner tries the assistant before saving it. */
export interface AssistantTestRequest {
  readonly name: string;
  readonly instructions: string;
  readonly knowledge: string;
  readonly messages: readonly AssistantTestMessage[];
}

export interface AssistantHandoff {
  readonly reason: string;
  readonly summary: string | null;
}

export interface AssistantTestReply {
  readonly reply: string | null;
  readonly handoff: AssistantHandoff | null;
}
