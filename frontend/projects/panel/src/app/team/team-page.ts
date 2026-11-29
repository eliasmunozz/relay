import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  RL_MENU,
  RlAlert,
  RlAvatar,
  RlBadge,
  RlButton,
  RlConfirmDialog,
  RlControl,
  RlGrid,
  RlPage,
  RlPageNav,
  RlSection,
  RlTag,
} from '@relay/shared';
import { LucideChevronDown, LucideMail, LucidePlus, LucideSearch } from '@lucide/angular';
import { forkJoin, finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import {
  CompanyView,
  CreatedMember,
  InvitationView,
  ManagedRole,
  MemberView,
  StructureView,
} from '../api/models';
import { SessionState } from '../api/session-state';
import { SettingsNav } from '../settings/settings-nav';
import { initialsOf } from '../ui/initials';
import { STATUS_LABELS, roleLabel } from '../ui/labels';
import {
  TeamActor,
  canCancelInvitation,
  canChangeRole,
  canManageMember,
  isSelf,
  manageableRoles,
} from './team-rules';
import { CreateMemberDialog } from './create-member-dialog';
import { InviteDialog } from './invite-dialog';
import { TemporaryPasswordDialog } from './temporary-password-dialog';
import { TeamAccessDialog } from './team-access-dialog';
import { accessLabels } from './team-access';

type OpenDialog = 'create' | 'invite';

const ROLE_ERROR_MESSAGE = 'No pudimos cambiar el rol. Inténtalo de nuevo.';
const CANCEL_INVITATION_ERROR_MESSAGE = 'No pudimos anular la invitación. Inténtalo de nuevo.';

@Component({
  selector: 'rl-team-page',
  imports: [
    DatePipe,
    RL_MENU,
    RlAlert,
    RlAvatar,
    RlBadge,
    RlButton,
    RlConfirmDialog,
    RlControl,
    RlGrid,
    RlPage,
    RlPageNav,
    RlSection,
    RlTag,
    LucideChevronDown,
    LucideMail,
    LucidePlus,
    LucideSearch,
    SettingsNav,
    CreateMemberDialog,
    InviteDialog,
    TemporaryPasswordDialog,
    TeamAccessDialog,
  ],
  templateUrl: './team-page.html',
  styleUrl: './team-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TeamPage {
  private readonly api = inject(PanelApi);
  private readonly session = inject(SessionState);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roleLabel = roleLabel;
  protected readonly statusLabels = STATUS_LABELS;
  protected readonly organizationName = computed(
    () => this.session.current()?.organizationName ?? '',
  );

  /** The signed-in user as the team rules see them; null only when the session is missing. */
  private readonly actor = computed<TeamActor | null>(() => {
    const role = this.session.role();
    const user = this.session.user();
    const current = this.session.current();
    return role && user && current ? { role, userId: user.id, memberId: current.memberId } : null;
  });
  protected readonly assignableRoles = computed<readonly ManagedRole[]>(() => {
    const actor = this.actor();
    return actor ? manageableRoles(actor.role) : [];
  });

  protected readonly initialsOf = initialsOf;
  protected readonly members = signal<MemberView[]>([]);
  /** Search text: filters the members by name or email, on the client. */
  protected readonly query = signal('');
  protected readonly visibleMembers = computed<readonly MemberView[]>(() => {
    const text = this.query().trim().toLocaleLowerCase('es');
    if (text === '') {
      return this.members();
    }
    return this.members().filter(
      (member) =>
        member.name.toLocaleLowerCase('es').includes(text) ||
        member.email.toLocaleLowerCase('es').includes(text),
    );
  });
  protected readonly memberSummary = computed(() => {
    const count = this.members().length;
    return count === 1 ? '1 persona' : `${count} personas`;
  });
  protected readonly invitations = signal<InvitationView[]>([]);
  /** Companies with their areas and sites: names for the access tags and the access dialog. */
  protected readonly structure = signal<StructureView | null>(null);
  protected readonly companies = computed<readonly CompanyView[]>(
    () => this.structure()?.companies ?? [],
  );
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly busyMemberId = signal<string | null>(null);
  protected readonly busyInvitationId = signal<string | null>(null);
  protected readonly openDialog = signal<OpenDialog | null>(null);
  protected readonly passwordTarget = signal<MemberView | null>(null);
  /** Member waiting for the disable or enable confirmation. */
  protected readonly statusTarget = signal<MemberView | null>(null);
  protected readonly statusBusy = signal(false);
  protected readonly areasTarget = signal<MemberView | null>(null);

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    forkJoin({
      members: this.api.listMembers(),
      invitations: this.api.listInvitations(),
      structure: this.api.structure(),
    })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ members, invitations, structure }) => {
          this.members.set(members);
          this.invitations.set(invitations);
          this.structure.set(structure);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  protected isSelf(member: MemberView): boolean {
    const actor = this.actor();
    return actor !== null && isSelf(actor, member);
  }

  protected mayManage(member: MemberView): boolean {
    const actor = this.actor();
    return actor !== null && canManageMember(actor, member);
  }

  protected mayChangeRole(member: MemberView): boolean {
    const actor = this.actor();
    return actor !== null && canChangeRole(actor, member);
  }

  /** Areas of an agent can be set by whoever may manage the agent. OWNER and ADMIN see every area. */
  protected mayEditAreas(member: MemberView): boolean {
    return member.role === 'AGENT' && this.mayManage(member);
  }

  protected areaTags(member: MemberView): string[] {
    return accessLabels(member.teamAccess, this.companies());
  }

  protected mayCancelInvitation(invitation: InvitationView): boolean {
    const actor = this.actor();
    return actor !== null && canCancelInvitation(actor, invitation);
  }

  protected changeRole(member: MemberView, event: Event): void {
    const select = event.target as HTMLSelectElement;
    const role = select.value as ManagedRole;
    if (role === member.role || this.busyMemberId() !== null) {
      return;
    }

    this.clearMessages();
    this.busyMemberId.set(member.id);
    this.api
      .changeMemberRole(member.id, role)
      .pipe(
        finalize(() => this.busyMemberId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => this.replaceMember(updated),
        error: () => {
          select.value = member.role;
          this.actionError.set(ROLE_ERROR_MESSAGE);
        },
      });
  }

  protected askStatusChange(member: MemberView): void {
    this.clearMessages();
    this.statusTarget.set(member);
  }

  protected onSearch(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }

  protected statusMessage(member: MemberView): string {
    return member.status === 'ACTIVE'
      ? `${member.name} no podrá entrar al panel hasta que la reactives.`
      : `${member.name} podrá volver a entrar al panel.`;
  }

  protected cancelStatusChange(): void {
    if (!this.statusBusy()) {
      this.statusTarget.set(null);
    }
  }

  protected confirmStatusChange(): void {
    const member = this.statusTarget();
    if (member === null || this.statusBusy()) {
      return;
    }

    const disabling = member.status === 'ACTIVE';
    const request = disabling
      ? this.api.disableMember(member.id)
      : this.api.enableMember(member.id);

    this.statusBusy.set(true);
    request
      .pipe(
        finalize(() => this.statusBusy.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => {
          this.replaceMember(updated);
          this.statusTarget.set(null);
          this.notice.set(
            disabling ? `Desactivamos a ${updated.name}.` : `Reactivamos a ${updated.name}.`,
          );
        },
        error: () => {
          this.statusTarget.set(null);
          this.actionError.set(
            disabling
              ? 'No pudimos desactivar a esa persona. Inténtalo de nuevo.'
              : 'No pudimos reactivar a esa persona. Inténtalo de nuevo.',
          );
        },
      });
  }

  protected onMemberCreated(result: CreatedMember): void {
    this.openDialog.set(null);
    this.members.update((list) => [...list, result.member]);
    this.notice.set(
      result.existingUser
        ? 'Esa persona ya tenía cuenta: la agregamos con su contraseña actual.'
        : `Creamos la cuenta de ${result.member.name}. Deberá cambiar su contraseña al entrar por primera vez.`,
    );
  }

  protected onInvitationSent(invitation: InvitationView): void {
    // A new invitation to the same email replaces the pending one.
    this.invitations.update((list) => [
      invitation,
      ...list.filter((item) => item.email !== invitation.email),
    ]);
  }

  protected onAccessSaved(updated: MemberView): void {
    this.areasTarget.set(null);
    this.replaceMember(updated);
    this.notice.set(`Actualizamos las áreas de ${updated.name}.`);
  }

  protected onTemporaryPasswordSaved(member: MemberView): void {
    this.passwordTarget.set(null);
    this.notice.set(
      `Asignamos una contraseña temporal a ${member.name}. Deberá cambiarla al entrar.`,
    );
  }

  protected cancelInvitation(invitation: InvitationView): void {
    if (this.busyInvitationId() !== null) {
      return;
    }

    this.clearMessages();
    this.busyInvitationId.set(invitation.id);
    this.api
      .cancelInvitation(invitation.id)
      .pipe(
        finalize(() => this.busyInvitationId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.invitations.update((list) => list.filter((item) => item.id !== invitation.id));
        },
        error: () => this.actionError.set(CANCEL_INVITATION_ERROR_MESSAGE),
      });
  }

  private replaceMember(updated: MemberView): void {
    this.members.update((list) => list.map((item) => (item.id === updated.id ? updated : item)));
  }

  private clearMessages(): void {
    this.notice.set(null);
    this.actionError.set(null);
  }
}
