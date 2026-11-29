import { InvitationView, ManagedRole, MemberView, Role } from '../api/models';

/** The signed-in user as the team rules see them. */
export interface TeamActor {
  readonly role: Role;
  readonly userId: string;
  readonly memberId: string;
}

/** Roles the actor can give to members and invitations: OWNER gives ADMIN and AGENT, ADMIN gives AGENT. */
export function manageableRoles(actorRole: Role): readonly ManagedRole[] {
  switch (actorRole) {
    case 'OWNER':
      return ['ADMIN', 'AGENT'];
    case 'ADMIN':
      return ['AGENT'];
    case 'AGENT':
      return [];
  }
}

/** The team page is for OWNER and ADMIN only. */
export function canManageTeam(role: Role | null): boolean {
  return role === 'OWNER' || role === 'ADMIN';
}

export function isSelf(actor: TeamActor, member: MemberView): boolean {
  return member.id === actor.memberId || member.userId === actor.userId;
}

/** Nobody acts on the OWNER or on themselves (their own password goes through /me/password). */
export function canManageMember(actor: TeamActor, member: MemberView): boolean {
  if (isSelf(actor, member) || member.role === 'OWNER') {
    return false;
  }
  return (manageableRoles(actor.role) as readonly Role[]).includes(member.role);
}

/** Only the OWNER changes roles, and only between ADMIN and AGENT. */
export function canChangeRole(actor: TeamActor, member: MemberView): boolean {
  return actor.role === 'OWNER' && canManageMember(actor, member);
}

/** Disabling and enabling follow the same rule as managing the member. */
export function canChangeStatus(actor: TeamActor, member: MemberView): boolean {
  return canManageMember(actor, member);
}

/** Temporary passwords follow the same rule as managing the member. */
export function canSetTemporaryPassword(actor: TeamActor, member: MemberView): boolean {
  return canManageMember(actor, member);
}

/**
 * Pending invitations: the actor can cancel the ones for roles they can give.
 * The contract does not say it; the server has the final word.
 */
export function canCancelInvitation(actor: TeamActor, invitation: InvitationView): boolean {
  return (manageableRoles(actor.role) as readonly Role[]).includes(invitation.role);
}
