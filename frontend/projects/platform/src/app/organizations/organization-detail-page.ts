import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { LucideMail, LucideUserPlus } from '@lucide/angular';
import {
  RlAlert,
  RlAvatar,
  RlBadge,
  RlButton,
  RlConfirmDialog,
  RlGrid,
  RlPage,
  RlSection,
} from '@relay/shared';
import { forkJoin } from 'rxjs';
import { PlatformApi } from '../api/platform-api';
import { CreatedMember, InvitationView, MemberView, OrganizationSummary } from '../api/models';
import { statusOf } from '../api/problem-detail';
import { InvitationDialog } from './invitation-dialog';
import { MemberCreateDialog } from './member-create-dialog';
import { MemberPasswordDialog } from './member-password-dialog';
import { OrganizationAiSection } from './organization-ai-section';
import { ROLE_LABELS, STATUS_LABELS, initialsOf } from './member-rules';
import { REACTIVATE_MESSAGE, SUSPEND_MESSAGE } from './organization-rules';

type LoadError = 'not-found' | 'failed';

const EXISTING_MEMBER_NOTICE =
  'Esa persona ya tenía cuenta en Relay: se añadió a la organización con su contraseña actual.';

@Component({
  selector: 'rl-organization-detail-page',
  imports: [
    DatePipe,
    InvitationDialog,
    MemberCreateDialog,
    MemberPasswordDialog,
    OrganizationAiSection,
    LucideMail,
    LucideUserPlus,
    RlAlert,
    RlAvatar,
    RlBadge,
    RlButton,
    RlConfirmDialog,
    RlGrid,
    RlPage,
    RlSection,
  ],
  templateUrl: './organization-detail-page.html',
  styleUrl: './organization-detail-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationDetailPage {
  /** Bound from the `:id` route parameter. */
  readonly id = input.required<string>();

  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roleLabels = ROLE_LABELS;
  protected readonly statusLabels = STATUS_LABELS;
  protected readonly initialsOf = initialsOf;
  protected readonly suspendMessage = SUSPEND_MESSAGE;
  protected readonly reactivateMessage = REACTIVATE_MESSAGE;

  protected readonly organization = signal<OrganizationSummary | null>(null);
  protected readonly members = signal<MemberView[]>([]);
  protected readonly invitations = signal<InvitationView[]>([]);
  protected readonly loading = signal(true);
  protected readonly loadError = signal<LoadError | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly openDialog = signal<'create' | 'invite' | null>(null);
  protected readonly passwordMember = signal<MemberView | null>(null);
  protected readonly statusDialogOpen = signal(false);
  protected readonly statusBusy = signal(false);
  protected readonly revokingId = signal<string | null>(null);

  protected readonly active = computed(() => this.organization()?.status === 'ACTIVE');
  protected readonly membersSummary = computed(() => {
    const count = this.members().length;
    return `${count} ${count === 1 ? 'persona' : 'personas'}`;
  });
  /** The owner role is offered only while nobody holds it. */
  protected readonly ownerAllowed = computed(
    () => !this.members().some((member) => member.role === 'OWNER'),
  );

  constructor() {
    effect(() => {
      const id = this.id();
      untracked(() => this.load(id));
    });
  }

  protected retry(): void {
    this.load(this.id());
  }

  protected askStatusChange(): void {
    this.actionError.set(null);
    this.statusDialogOpen.set(true);
  }

  protected cancelStatusChange(): void {
    this.statusDialogOpen.set(false);
  }

  protected changeStatus(): void {
    if (this.statusBusy()) {
      return;
    }
    const suspending = this.active();
    const id = this.id();
    const request = suspending
      ? this.api.suspendOrganization(id)
      : this.api.reactivateOrganization(id);

    this.actionError.set(null);
    this.statusBusy.set(true);
    request.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (updated) => {
        this.organization.set(updated);
        this.statusBusy.set(false);
        this.statusDialogOpen.set(false);
      },
      error: () => {
        this.statusBusy.set(false);
        this.statusDialogOpen.set(false);
        this.actionError.set(
          suspending
            ? 'No pudimos suspender la organización. Inténtalo de nuevo.'
            : 'No pudimos reactivar la organización. Inténtalo de nuevo.',
        );
      },
    });
  }

  protected openPasswordDialog(member: MemberView): void {
    this.passwordMember.set(member);
  }

  protected onMemberCreated(created: CreatedMember): void {
    this.members.update((list) => [...list, created.member]);
    this.openDialog.set(null);
    this.notice.set(
      created.existingUser
        ? EXISTING_MEMBER_NOTICE
        : 'Usuario creado. Deberá cambiar la contraseña temporal al entrar por primera vez.',
    );
  }

  protected onInvitationCreated(invitation: InvitationView): void {
    // A new invitation to the same email replaces the previous one on the server.
    const email = invitation.email.toLowerCase();
    this.invitations.update((list) => [
      invitation,
      ...list.filter((item) => item.email.toLowerCase() !== email),
    ]);
  }

  protected onPasswordSet(): void {
    this.passwordMember.set(null);
    this.notice.set('Listo. La persona deberá cambiarla al entrar.');
  }

  protected revoke(invitation: InvitationView): void {
    if (this.revokingId() !== null) {
      return;
    }
    this.actionError.set(null);
    this.revokingId.set(invitation.id);
    this.api
      .revokeInvitation(this.id(), invitation.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.invitations.update((list) => list.filter((item) => item.id !== invitation.id));
          this.revokingId.set(null);
          this.notice.set('Invitación anulada.');
        },
        error: () => {
          this.revokingId.set(null);
          this.actionError.set('No pudimos anular la invitación. Inténtalo de nuevo.');
        },
      });
  }

  private load(id: string): void {
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({
      organization: this.api.getOrganization(id),
      members: this.api.listMembers(id),
      invitations: this.api.listInvitations(id),
    })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ organization, members, invitations }) => {
          this.organization.set(organization);
          this.members.set(members);
          this.invitations.set(invitations);
          this.loading.set(false);
        },
        error: (error: unknown) => {
          this.loadError.set(statusOf(error) === 404 ? 'not-found' : 'failed');
          this.loading.set(false);
        },
      });
  }
}
