export type OrganizationStatus = 'ACTIVE' | 'SUSPENDED';

export type Role = 'OWNER' | 'ADMIN' | 'AGENT';

export type MemberStatus = 'ACTIVE' | 'DISABLED';

export interface PlatformSession {
  readonly email: string;
}

export interface PlatformCredentials {
  readonly email: string;
  readonly password: string;
}

export interface OrganizationSummary {
  readonly id: string;
  readonly name: string;
  readonly slug: string;
  readonly status: OrganizationStatus;
  readonly createdAt: string;
}

/** The first owner of a new organization. Without a password the server sends an invitation. */
export interface NewOwner {
  readonly name: string;
  readonly email: string;
  readonly password?: string;
}

export interface NewOrganization {
  readonly name: string;
  readonly slug: string;
  readonly owner: NewOwner;
}

export interface CreatedOrganization {
  readonly organization: OrganizationSummary;
  readonly ownerExistingUser: boolean;
  readonly invitationLink: string | null;
}

export interface TeamAccess {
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
  readonly teamAccess: readonly TeamAccess[];
}

export interface NewMember {
  readonly name: string;
  readonly email: string;
  readonly role: Role;
  readonly password: string;
}

export interface CreatedMember {
  readonly member: MemberView;
  readonly existingUser: boolean;
}

export interface InvitationView {
  readonly id: string;
  readonly email: string;
  readonly role: Role;
  readonly expiresAt: string;
  readonly createdAt: string;
}

export interface NewInvitation {
  readonly email: string;
  readonly role: Role;
}

export interface CreatedInvitation {
  readonly invitation: InvitationView;
  readonly link: string;
}

/** Error body of 400, 409 and 429 responses. `errors` maps field names to Spanish messages. */
export interface ProblemDetail {
  readonly title?: string;
  readonly detail?: string;
  readonly errors?: Readonly<Record<string, string>>;
}

/** AI for one organization this month (tokens = input plus output). */
export interface OrganizationAi {
  /** Whether the server has an API key. */
  configured: boolean;
  enabled: boolean;
  monthlyTokenLimit: number;
  usedThisMonth: number;
  available: boolean;
}

export interface AiConnectionTest {
  model: string;
  reply: string;
}
