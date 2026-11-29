import { describe, expect, it } from 'vitest';
import { InvitationView, MemberView, Role } from '../api/models';
import {
  TeamActor,
  canCancelInvitation,
  canChangeRole,
  canChangeStatus,
  canManageMember,
  canManageTeam,
  canSetTemporaryPassword,
  manageableRoles,
} from './team-rules';

function member(role: Role, overrides: Partial<MemberView> = {}): MemberView {
  return {
    id: `member-${role.toLowerCase()}`,
    userId: `user-${role.toLowerCase()}`,
    name: 'Persona',
    email: 'persona@relay.test',
    role,
    status: 'ACTIVE',
    createdAt: '2026-10-01T10:00:00Z',
    teamAccess: [],
    ...overrides,
  };
}

function actor(role: Role): TeamActor {
  return { role, userId: `user-${role.toLowerCase()}`, memberId: `member-${role.toLowerCase()}` };
}

describe('team rules', () => {
  it('lets only OWNER and ADMIN into the team page', () => {
    expect(canManageTeam('OWNER')).toBe(true);
    expect(canManageTeam('ADMIN')).toBe(true);
    expect(canManageTeam('AGENT')).toBe(false);
    expect(canManageTeam(null)).toBe(false);
  });

  it('gives each role the roles it may assign', () => {
    expect(manageableRoles('OWNER')).toEqual(['ADMIN', 'AGENT']);
    expect(manageableRoles('ADMIN')).toEqual(['AGENT']);
    expect(manageableRoles('AGENT')).toEqual([]);
  });

  it('lets the OWNER manage ADMIN and AGENT members', () => {
    expect(canManageMember(actor('OWNER'), member('ADMIN'))).toBe(true);
    expect(canManageMember(actor('OWNER'), member('AGENT'))).toBe(true);
  });

  it('lets the ADMIN manage AGENT members only', () => {
    expect(canManageMember(actor('ADMIN'), member('AGENT'))).toBe(true);
    expect(canManageMember(actor('ADMIN'), member('ADMIN'))).toBe(false);
    expect(canManageMember(actor('ADMIN'), member('OWNER'))).toBe(false);
  });

  it('never lets anybody act on the OWNER', () => {
    expect(canManageMember(actor('OWNER'), member('OWNER', { id: 'other-owner' }))).toBe(false);
    expect(canManageMember(actor('ADMIN'), member('OWNER', { id: 'other-owner' }))).toBe(false);
  });

  it('never lets a member act on themselves', () => {
    expect(canManageMember(actor('OWNER'), member('OWNER'))).toBe(false);
    expect(canManageMember(actor('ADMIN'), member('ADMIN'))).toBe(false);
    // An ADMIN may manage AGENT members, but not their own record.
    const self = member('ADMIN', { id: 'member-admin', userId: 'user-admin' });
    expect(canManageMember(actor('ADMIN'), self)).toBe(false);
    const selfAsAgent = member('AGENT', { id: 'member-admin', userId: 'user-admin' });
    expect(canManageMember(actor('ADMIN'), selfAsAgent)).toBe(false);
  });

  it('lets only the OWNER change roles, and only for manageable members', () => {
    expect(canChangeRole(actor('OWNER'), member('ADMIN'))).toBe(true);
    expect(canChangeRole(actor('ADMIN'), member('AGENT'))).toBe(false);
    expect(canChangeRole(actor('OWNER'), member('OWNER', { id: 'other-owner' }))).toBe(false);
  });

  it('applies the management rule to status and temporary passwords', () => {
    const agent = member('AGENT');
    expect(canChangeStatus(actor('ADMIN'), agent)).toBe(true);
    expect(canSetTemporaryPassword(actor('ADMIN'), agent)).toBe(true);
    expect(canChangeStatus(actor('AGENT'), agent)).toBe(false);
    expect(canSetTemporaryPassword(actor('AGENT'), agent)).toBe(false);
  });

  it('lets each actor cancel invitations for the roles they can give', () => {
    const invitation = (role: InvitationView['role']): InvitationView => ({
      id: 'inv-1',
      email: 'nueva@relay.test',
      role,
      expiresAt: '2026-10-24T10:00:00Z',
      createdAt: '2026-10-17T10:00:00Z',
    });
    expect(canCancelInvitation(actor('OWNER'), invitation('ADMIN'))).toBe(true);
    expect(canCancelInvitation(actor('ADMIN'), invitation('ADMIN'))).toBe(false);
    expect(canCancelInvitation(actor('ADMIN'), invitation('AGENT'))).toBe(true);
  });
});
