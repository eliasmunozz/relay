import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  viewChildren,
} from '@angular/core';
import { LucideSearch } from '@lucide/angular';
import { RlButton, RlControl, RlCount, RlCountTone, RlEmptyState } from '@relay/shared';
import { ConversationListItem } from './conversation-list-item';
import { InboxTab } from './inbox.models';
import { INBOX_TABS, InboxStore } from './inbox.store';

const COUNT_TONE: Readonly<Record<InboxTab, RlCountTone>> = {
  waiting: 'danger',
  ai: 'info',
  mine: 'neutral',
  all: 'neutral',
};

/** The queue: dark tabs, the search and the conversations, the longest wait marked by its stripe. */
@Component({
  selector: 'rl-conversation-list',
  imports: [RlButton, RlControl, RlCount, RlEmptyState, ConversationListItem, LucideSearch],
  templateUrl: './conversation-list.html',
  styleUrl: './conversation-list.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'region', 'aria-label': 'Cola de conversaciones' },
})
export class ConversationList {
  protected readonly store = inject(InboxStore);
  protected readonly tabs = INBOX_TABS;
  protected readonly countTone = COUNT_TONE;

  private readonly tabButtons = viewChildren<ElementRef<HTMLButtonElement>>('tabButton');

  protected onSearch(event: Event): void {
    this.store.setQuery((event.target as HTMLInputElement).value);
  }

  protected onTabKeydown(event: KeyboardEvent, index: number): void {
    const last = this.tabs.length - 1;
    const targets: Record<string, number> = {
      ArrowRight: index === last ? 0 : index + 1,
      ArrowLeft: index === 0 ? last : index - 1,
      Home: 0,
      End: last,
    };
    const next = targets[event.key];
    if (next === undefined) return;
    event.preventDefault();
    this.store.selectTab(this.tabs[next].id);
    this.tabButtons()[next]?.nativeElement.focus();
  }
}
