import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { LucideArrowLeft, LucideEllipsis, LucideHand } from '@lucide/angular';
import { RL_MENU, RlAlert, RlAvatar, RlBadge, RlBadgeTone, RlButton, RlConfirmDialog } from '@relay/shared';
import { Observable, finalize } from 'rxjs';
import { ConversationView as Conversation } from '../api/models';
import { initialsOf } from '../ui/initials';
import {
  ConversationAction,
  actionLabel,
  contactDetailsOf,
  contactNameOf,
  conversationActions,
  statusBadgeTone,
  statusLabel,
  waitingLabel,
  withDayLabels,
} from './inbox-rules';
import { InboxStore } from './inbox.store';
import { MessageBubble } from './message-bubble';
import { MessageComposer } from './message-composer';
import { ReassignDialog, ReassignMode } from './reassign-dialog';

/** A dialog open for one conversation. */
interface OpenDialog {
  readonly kind: 'close' | 'reassign';
  readonly conversationId: string;
}

@Component({
  selector: 'rl-conversation-view',
  imports: [
    NgTemplateOutlet,
    RL_MENU,
    RlAlert,
    RlAvatar,
    RlBadge,
    RlButton,
    RlConfirmDialog,
    MessageBubble,
    MessageComposer,
    LucideArrowLeft,
    LucideEllipsis,
    LucideHand,
    ReassignDialog,
  ],
  templateUrl: './conversation-view.html',
  styleUrl: './conversation-view.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'region', 'aria-label': 'Conversación' },
})
export class ConversationView {
  protected readonly store = inject(InboxStore);
  protected readonly rows = computed(() => withDayLabels(this.store.messages(), this.store.now()));
  protected readonly contactName = contactNameOf;
  protected readonly contactDetails = contactDetailsOf;
  private readonly destroyRef = inject(DestroyRef);

  protected readonly dialog = signal<OpenDialog | null>(null);

  constructor() {
    // A dialog belongs to the conversation it opened for: it closes when the view shows another one.
    effect(() => {
      this.store.selectedConversationId();
      untracked(() => this.dialog.set(null));
    });
  }

  protected initialsOf(conversation: Conversation): string {
    return initialsOf(contactNameOf(conversation));
  }

  protected statusText(conversation: Conversation): string {
    return statusLabel(conversation, this.store.memberId());
  }

  protected statusToneOf(conversation: Conversation): RlBadgeTone {
    return statusBadgeTone(conversation, this.store.memberId());
  }

  /** Take goes in the bar under the messages; the header keeps the rest. */
  protected headActionsOf(conversation: Conversation): readonly ConversationAction[] {
    return this.actionsOf(conversation).filter((action) => action !== 'take');
  }

  protected canTake(conversation: Conversation): boolean {
    return this.actionsOf(conversation).includes('take');
  }

  protected actionText(action: ConversationAction, conversation: Conversation): string {
    return this.store.pendingAction()?.kind === action
      ? 'Espera…'
      : this.actionLabelOf(action, conversation);
  }

  protected siteName(conversation: Conversation): string {
    return this.store.sitesById()[conversation.siteId]?.name ?? '';
  }

  protected teamName(conversation: Conversation): string {
    return this.store.teamsById()[conversation.teamId]?.name ?? '';
  }

  protected waiting(conversation: Conversation): string {
    return waitingLabel(conversation, this.store.now());
  }

  protected actionsOf(conversation: Conversation): readonly ConversationAction[] {
    return conversationActions(conversation, this.store.role(), this.store.memberId());
  }

  protected actionLabelOf(action: ConversationAction, conversation: Conversation): string {
    return actionLabel(action, conversation.status);
  }

  protected reassignModeOf(conversation: Conversation): ReassignMode {
    return conversation.status === 'WAITING' ? 'assign' : 'reassign';
  }

  protected isOpen(conversation: Conversation, kind: OpenDialog['kind']): boolean {
    const open = this.dialog();
    return open !== null && open.kind === kind && open.conversationId === conversation.id;
  }

  protected perform(action: ConversationAction, conversation: Conversation): void {
    if (this.store.pendingAction() !== null) {
      return;
    }
    switch (action) {
      case 'take':
        this.run(this.store.take(conversation.id));
        return;
      case 'release':
        this.run(this.store.release(conversation.id));
        return;
      case 'close':
        this.dialog.set({ kind: 'close', conversationId: conversation.id });
        return;
      case 'reassign':
        this.dialog.set({ kind: 'reassign', conversationId: conversation.id });
        return;
    }
  }

  protected closeConversation(conversation: Conversation): void {
    if (this.store.pendingAction() !== null) {
      return;
    }
    this.run(this.store.close(conversation.id), () => this.dialog.set(null));
  }

  /** Errors other than a conflict or a missing conversation are shown here; the store handles those. */
  private run(action: Observable<Conversation>, done?: () => void): void {
    action
      .pipe(
        finalize(() => done?.()),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        error: () => this.store.reportActionFailure(),
      });
  }
}
