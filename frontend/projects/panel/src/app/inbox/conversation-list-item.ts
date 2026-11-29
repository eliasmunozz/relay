import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { LucideClock } from '@lucide/angular';
import { RlAvatar, RlBadge, RlCount, RlTag } from '@relay/shared';
import { ConversationView as Conversation } from '../api/models';
import { initialsOf } from '../ui/initials';
import {
  contactNameOf,
  listTimeLabel,
  statusBadgeTone,
  statusLabel,
  toneFor,
  urgencyOf,
  waitingLabel,
} from './inbox-rules';
import { InboxStore } from './inbox.store';

@Component({
  selector: 'rl-conversation-list-item',
  imports: [RlAvatar, RlBadge, RlCount, RlTag, LucideClock],
  templateUrl: './conversation-list-item.html',
  styleUrl: './conversation-list-item.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConversationListItem {
  private readonly store = inject(InboxStore);

  readonly conversation = input.required<Conversation>();
  readonly selected = input(false);
  readonly picked = output<string>();

  protected readonly name = computed(() => contactNameOf(this.conversation()));
  protected readonly initials = computed(() => initialsOf(this.name()));
  protected readonly waiting = computed(() => this.conversation().status === 'WAITING');
  /** The assistant attends it: the list shows it like a waiting one, with the IA tag. */
  protected readonly ai = computed(() => this.conversation().status === 'AI');
  protected readonly urgency = computed(() => urgencyOf(this.conversation(), this.store.now()));
  protected readonly siteName = computed(
    () => this.store.sitesById()[this.conversation().siteId]?.name ?? '',
  );
  protected readonly teamName = computed(
    () => this.store.teamsById()[this.conversation().teamId]?.name ?? '',
  );
  protected readonly teamTone = computed(() => toneFor(this.conversation().teamId));
  protected readonly time = computed(() =>
    listTimeLabel(this.conversation().lastMessageAt, this.store.now()),
  );
  protected readonly preview = computed(() => this.conversation().lastMessage?.body ?? '');
  protected readonly wait = computed(() => waitingLabel(this.conversation(), this.store.now()));
  protected readonly statusText = computed(() =>
    statusLabel(this.conversation(), this.store.memberId()),
  );
  protected readonly statusTone = computed(() =>
    statusBadgeTone(this.conversation(), this.store.memberId()),
  );
}
