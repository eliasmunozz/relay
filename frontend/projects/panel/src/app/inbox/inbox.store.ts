import { Injectable, computed, inject, signal } from '@angular/core';
import {
  EMPTY,
  Observable,
  Subscription,
  catchError,
  defer,
  finalize,
  forkJoin,
  tap,
  throwError,
} from 'rxjs';
import { problemOf, statusOf } from '../api/problem';
import {
  CompanyView,
  ConversationEvent,
  ConversationView,
  MessageView,
  SiteView,
  StructureView,
  TeamView,
} from '../api/models';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { SessionState } from '../api/session-state';
import { InboxTab } from './inbox.models';
import {
  ConversationAction,
  byActivityDesc,
  isFromContact,
  matchesQuery,
  matchesTab,
  mergeMessages,
  replyLockReason,
  staysInList,
} from './inbox-rules';

export const INBOX_TABS: readonly { readonly id: InboxTab; readonly label: string }[] = [
  { id: 'waiting', label: 'No tomadas' },
  { id: 'ai', label: 'Con IA' },
  { id: 'mine', label: 'Mis chats' },
  { id: 'all', label: 'Todas' },
];

export type LoadStatus = 'loading' | 'ready' | 'error';

/** Shown where the open conversation was, when it is no longer this member's to see. */
export const GONE_NOTICE = 'Esta conversación ya no está disponible.';
/** Shown when an action fails for a reason other than a conflict or a missing conversation. */
export const ACTION_FAILED_MESSAGE = 'No pudimos completar la acción. Inténtalo de nuevo.';
const CONFLICT_MESSAGE = 'Otro ejecutivo ya la tomó o la movió. Revisa la bandeja.';

/** The queue action in flight. Only one runs at a time; the header waits for it. */
export interface PendingAction {
  readonly kind: ConversationAction;
  readonly conversationId: string;
}

/** The waiting times refresh this often. */
const CLOCK_INTERVAL_MS = 60_000;

function indexById<T extends { readonly id: string }>(
  items: readonly T[],
): Partial<Record<string, T>> {
  return Object.fromEntries(items.map((item) => [item.id, item]));
}

/** The member's own queue; the server sends each member only what they may see. */
export const MEMBER_EVENTS = '/user/queue/events';

/** The conversation as the list shows it: the open one has nothing unread. */
function withReadState(conversation: ConversationView, openId: string | null): ConversationView {
  return conversation.id === openId ? { ...conversation, unread: 0 } : conversation;
}

/**
 * State of the inbox: the conversations of the member, the open one and its messages.
 *
 * Real-time rule: a snapshot from the server can be older than an event that arrived while it was
 * loading. Events that arrive during a load are kept and applied after the snapshot.
 */
@Injectable({ providedIn: 'root' })
export class InboxStore {
  private readonly api = inject(PanelApi);
  private readonly realtime = inject(RealtimeClient);
  private readonly session = inject(SessionState);

  readonly status = signal<LoadStatus>('loading');
  readonly structure = signal<StructureView>({ companies: [] });
  readonly conversations = signal<readonly ConversationView[]>([]);

  readonly selectedConversationId = signal<string | null>(null);
  readonly openConversation = signal<ConversationView | null>(null);
  readonly openStatus = signal<LoadStatus>('ready');
  readonly messages = signal<readonly MessageView[]>([]);

  readonly selectedSiteId = signal<string | null>(null);
  readonly tab = signal<InboxTab>('waiting');
  readonly areaId = signal<string | null>(null);
  readonly query = signal('');

  /** Why the view went blank, shown in its place. Cleared when another conversation is picked. */
  readonly notice = signal<string | null>(null);
  /** Alert of the open conversation: a conflict, or a failed action. */
  readonly actionError = signal<string | null>(null);
  readonly pendingAction = signal<PendingAction | null>(null);

  /** Refreshed every minute; drives the waiting times. */
  readonly now = signal(Date.now());

  readonly role = this.session.role;
  readonly memberId = computed(() => this.session.current()?.memberId ?? null);
  readonly organizationName = computed(() => this.session.current()?.organizationName ?? '');

  readonly companies = computed<readonly CompanyView[]>(() => this.structure().companies);
  /** The sidebar groups sites by company only when there are several. */
  readonly multiCompany = computed(() => this.companies().length > 1);
  readonly sitesById = computed(() =>
    indexById<SiteView>(this.companies().flatMap((company) => company.sites)),
  );
  readonly teams = computed<readonly TeamView[]>(() =>
    this.companies().flatMap((company) => company.teams),
  );
  readonly teamsById = computed(() => indexById<TeamView>(this.teams()));

  readonly waitingBySite = computed<Readonly<Record<string, number>>>(() => {
    const counts: Record<string, number> = {};
    for (const conversation of this.conversations()) {
      if (conversation.status === 'WAITING') {
        counts[conversation.siteId] = (counts[conversation.siteId] ?? 0) + 1;
      }
    }
    return counts;
  });

  readonly waitingTotal = computed(
    () => this.conversations().filter((c) => c.status === 'WAITING').length,
  );

  readonly siteConversations = computed(() => {
    const siteId = this.selectedSiteId();
    const all = this.conversations();
    return siteId ? all.filter((c) => c.siteId === siteId) : all;
  });

  readonly tabCounts = computed<Readonly<Record<InboxTab, number>>>(() => {
    const list = this.siteConversations();
    const memberId = this.memberId();
    return {
      waiting: list.filter((c) => matchesTab(c, 'waiting', memberId)).length,
      ai: list.filter((c) => matchesTab(c, 'ai', memberId)).length,
      mine: list.filter((c) => matchesTab(c, 'mine', memberId)).length,
      all: list.length,
    };
  });

  readonly visibleConversations = computed(() => {
    const tab = this.tab();
    const areaId = this.areaId();
    const query = this.query().trim().toLocaleLowerCase('es');
    const memberId = this.memberId();
    return this.siteConversations()
      .filter(
        (c) =>
          matchesTab(c, tab, memberId) &&
          (!areaId || c.teamId === areaId) &&
          (!query || matchesQuery(c, query)),
      )
      .sort(byActivityDesc);
  });

  /** Why the composer is locked for the open conversation; null when the member can reply. */
  readonly replyLock = computed(() =>
    replyLockReason(this.openConversation(), this.role(), this.memberId()),
  );
  readonly canReply = computed(() => this.openConversation() !== null && this.replyLock() === null);

  private listRequest: Subscription | null = null;
  /** Conversations that changed while the list loads; replayed after the snapshot. */
  /** Changes that arrived while the list was loading: a conversation, or the id of one that is gone. */
  private listBuffer: (ConversationView | string)[] | null = null;
  private openRequest: Subscription | null = null;
  /** Conversation events that arrived while the open conversation loads. */
  private openBuffer: ConversationEvent[] | null = null;
  private setupRequest: Subscription | null = null;
  private eventsUnsubscribe: (() => void) | null = null;
  private reconnectUnsubscribe: (() => void) | null = null;
  private clockTimer: ReturnType<typeof setInterval> | null = null;

  /** Loads the inbox and goes live. The page calls it on enter, and again to retry. */
  start(): void {
    this.stop();
    this.reset();
    this.now.set(Date.now());
    this.realtime.connect();
    this.reconnectUnsubscribe = this.realtime.onReconnect(() => this.catchUp());
    this.clockTimer = setInterval(() => this.now.set(Date.now()), CLOCK_INTERVAL_MS);

    // The queue is subscribed before the list is read, so no change falls between the two.
    this.eventsUnsubscribe = this.realtime.subscribe<ConversationEvent>(MEMBER_EVENTS, (event) =>
      this.onEvent(event),
    );
    this.setupRequest = this.api.structure().subscribe({
      next: (structure) => {
        this.structure.set(structure);
        this.loadList();
      },
      error: () => this.status.set('error'),
    });
  }

  /** Leaves the inbox: drops the subscriptions, the timers and the socket. */
  stop(): void {
    this.setupRequest?.unsubscribe();
    this.setupRequest = null;
    this.listRequest?.unsubscribe();
    this.listRequest = null;
    this.listBuffer = null;
    this.closeOpen();
    this.eventsUnsubscribe?.();
    this.eventsUnsubscribe = null;
    this.reconnectUnsubscribe?.();
    this.reconnectUnsubscribe = null;
    if (this.clockTimer !== null) {
      clearInterval(this.clockTimer);
      this.clockTimer = null;
    }
    this.realtime.disconnect();
  }

  retry(): void {
    this.start();
  }

  retryOpen(): void {
    const conversationId = this.selectedConversationId();
    if (conversationId) {
      this.loadOpen(conversationId);
    }
  }

  selectSite(siteId: string | null): void {
    this.selectedSiteId.set(siteId);
  }

  /** Leaves the open conversation (the phone's back button): the view goes back to its placeholder. */
  clearSelection(): void {
    this.closeOpen();
    this.notice.set(null);
    this.actionError.set(null);
    this.selectedConversationId.set(null);
    this.openConversation.set(null);
    this.openStatus.set('ready');
    this.messages.set([]);
  }

  selectTab(tab: InboxTab): void {
    this.tab.set(tab);
  }

  selectArea(areaId: string | null): void {
    this.areaId.set(areaId);
  }

  setQuery(query: string): void {
    this.query.set(query);
  }

  selectConversation(conversationId: string): void {
    if (conversationId === this.selectedConversationId()) {
      return;
    }
    this.closeOpen();
    this.notice.set(null);
    this.actionError.set(null);
    this.selectedConversationId.set(conversationId);
    this.openConversation.set(null);
    this.messages.set([]);
    this.conversations.update((list) => list.map((c) => withReadState(c, conversationId)));
    this.loadOpen(conversationId);
  }

  /** Sends a reply. A waiting conversation becomes the member's on the server. */
  reply(conversationId: string, body: string): Observable<MessageView> {
    return this.api.reply(conversationId, body).pipe(
      tap((message) => {
        if (conversationId === this.selectedConversationId()) {
          this.addMessages([message]);
        }
      }),
    );
  }

  /**
   * Queue actions. The updated conversation is applied to the list and the open view as soon as
   * it arrives; the socket event that follows changes nothing twice. A 409 (someone else moved it)
   * shows the alert and reloads the open conversation; a 404 removes it. Other errors reach the
   * caller, which decides what to show (see reportActionFailure).
   */
  take(conversationId: string): Observable<ConversationView> {
    return this.act('take', conversationId, () => this.api.take(conversationId));
  }

  release(conversationId: string): Observable<ConversationView> {
    return this.act('release', conversationId, () => this.api.release(conversationId));
  }

  close(conversationId: string): Observable<ConversationView> {
    return this.act('close', conversationId, () => this.api.close(conversationId));
  }

  reassign(conversationId: string, memberId: string): Observable<ConversationView> {
    return this.act('reassign', conversationId, () => this.api.reassign(conversationId, memberId));
  }

  /** Shows the generic alert for an action that failed and whose caller does not show it. */
  reportActionFailure(): void {
    this.actionError.set(ACTION_FAILED_MESSAGE);
  }

  private act(
    kind: ConversationAction,
    conversationId: string,
    request: () => Observable<ConversationView>,
  ): Observable<ConversationView> {
    return defer(() => {
      this.pendingAction.set({ kind, conversationId });
      this.actionError.set(null);
      return request().pipe(
        tap((conversation) => this.applyActionResult(conversation)),
        catchError((error: unknown) => {
          const status = statusOf(error);
          if (status === 404) {
            this.leaveOpen(conversationId);
            return EMPTY;
          }
          if (status === 409) {
            this.conflict(conversationId, error);
            return EMPTY;
          }
          return throwError(() => error);
        }),
        finalize(() => this.pendingAction.set(null)),
      );
    });
  }

  private applyActionResult(conversation: ConversationView): void {
    if (conversation.id === this.selectedConversationId()) {
      this.onConversationEvent({
        type: 'conversation',
        conversationId: conversation.id,
        message: null,
        conversation,
      });
    } else {
      this.changedInList(conversation);
    }
  }

  private conflict(conversationId: string, error: unknown): void {
    this.actionError.set(problemOf(error).detail || CONFLICT_MESSAGE);
    if (conversationId === this.selectedConversationId()) {
      this.loadOpen(conversationId);
    }
  }

  /**
   * The conversation is no longer this member's to see. It leaves the list; when it is open, the
   * view goes blank with a notice.
   */
  private leaveOpen(conversationId: string): void {
    this.goneFromList(conversationId);
    if (conversationId !== this.selectedConversationId()) {
      return;
    }
    this.closeOpen();
    this.selectedConversationId.set(null);
    this.openConversation.set(null);
    this.messages.set([]);
    this.notice.set(GONE_NOTICE);
  }

  /**
   * Whether a 'gone' event for the open conversation is only the echo of the member's own action
   * (a close, a release or a reassignment in flight, or a view already showing it left the list).
   * Such a view stays as it is, with the state the server returned.
   */
  private echoOfOwnAction(conversationId: string): boolean {
    if (conversationId !== this.selectedConversationId()) {
      return false;
    }
    if (this.pendingAction()?.conversationId === conversationId) {
      return true;
    }
    const open = this.openConversation();
    return open !== null && !staysInList(open, this.role(), this.memberId());
  }

  private reset(): void {
    this.status.set('loading');
    this.structure.set({ companies: [] });
    this.conversations.set([]);
    this.selectedConversationId.set(null);
    this.openConversation.set(null);
    this.openStatus.set('ready');
    this.messages.set([]);
    this.selectedSiteId.set(null);
    this.tab.set('waiting');
    this.areaId.set(null);
    this.query.set('');
    this.notice.set(null);
    this.actionError.set(null);
    this.pendingAction.set(null);
  }

  private loadList(): void {
    this.listRequest?.unsubscribe();
    this.listBuffer = [];
    this.listRequest = this.api.conversations().subscribe({
      next: (list) => {
        const buffered = this.listBuffer ?? [];
        this.listBuffer = null;
        const openId = this.selectedConversationId();
        this.conversations.set(list.map((c) => withReadState(c, openId)));
        for (const change of buffered) {
          if (typeof change === 'string') {
            this.conversations.update((all) => all.filter((c) => c.id !== change));
          } else {
            this.putInList(change);
          }
        }
        this.status.set('ready');
      },
      error: () => {
        this.listBuffer = null;
        this.status.set('error');
      },
    });
  }

  /** Loads the open conversation. With `after`, only the messages newer than it are fetched. */
  private loadOpen(conversationId: string, after?: string): void {
    this.openRequest?.unsubscribe();
    this.openBuffer = [];
    if (after === undefined) {
      this.openStatus.set('loading');
    }
    this.openRequest = forkJoin({
      conversation: this.api.conversation(conversationId),
      messages: this.api.messages(conversationId, after),
    }).subscribe({
      next: ({ conversation, messages }) => {
        this.openConversation.set(conversation);
        this.changedInList(conversation);
        const fresh = this.addMessages(messages);
        const buffered = this.openBuffer ?? [];
        this.openBuffer = null;
        this.openStatus.set('ready');
        // Opening reads what the server counts as unread. A catch-up reads the visitor messages it brought.
        const missedVisitorMessage = after !== undefined && fresh.some(isFromContact);
        if (conversation.unread > 0 || missedVisitorMessage) {
          this.markRead(conversationId);
        }
        for (const event of buffered) {
          this.onConversationEvent(event);
        }
      },
      error: () => {
        this.openBuffer = null;
        this.openStatus.set('error');
      },
    });
  }

  private closeOpen(): void {
    this.openRequest?.unsubscribe();
    this.openRequest = null;
    this.openBuffer = null;
  }

  /** After a reconnect: the list is read again, and the open conversation gets the messages it missed. */
  private catchUp(): void {
    this.loadList();
    const conversationId = this.selectedConversationId();
    if (conversationId) {
      this.loadOpen(conversationId, this.messages().at(-1)?.id);
    }
  }

  /** One event of the member's queue: the list always, the open conversation when it is the one. */
  private onEvent(event: ConversationEvent): void {
    if (event.type === 'gone' || event.conversation === null) {
      if (this.echoOfOwnAction(event.conversationId)) {
        this.goneFromList(event.conversationId);
        return;
      }
      // No longer this member's to see (a colleague took it, or it was closed or reassigned)
      this.leaveOpen(event.conversationId);
      return;
    }
    this.changedInList(event.conversation);
    if (event.conversationId === this.selectedConversationId()) {
      this.onConversationEvent(event);
    }
  }

  private onConversationEvent(event: ConversationEvent): void {
    if (this.openBuffer) {
      this.openBuffer.push(event);
      return;
    }
    this.applyConversationEvent(event);
  }

  private applyConversationEvent(event: ConversationEvent): void {
    const { conversation, message } = event;
    if (conversation === null || conversation.id !== this.selectedConversationId()) {
      return;
    }
    this.changedInList(conversation);
    this.openConversation.set(conversation);
    if (message === null) {
      return;
    }
    const fresh = this.addMessages([message]);
    if (fresh.some(isFromContact)) {
      this.markRead(conversation.id);
    }
  }

  /** Adds the messages not shown yet and returns them. */
  private addMessages(incoming: readonly MessageView[]): MessageView[] {
    const known = new Set(this.messages().map((message) => message.id));
    const fresh = incoming.filter((message) => !known.has(message.id));
    if (fresh.length > 0) {
      this.messages.set(mergeMessages(this.messages(), fresh));
    }
    return fresh;
  }

  /** Marks the open conversation read up to its last message. Best effort: the list is already updated. */
  private markRead(conversationId: string): void {
    const last = this.messages().at(-1);
    if (!last) {
      return;
    }
    this.api.markRead(conversationId, last.id).subscribe({ error: () => undefined });
  }

  private changedInList(conversation: ConversationView): void {
    if (this.listBuffer) {
      this.listBuffer.push(conversation);
      return;
    }
    this.putInList(conversation);
  }

  private goneFromList(conversationId: string): void {
    if (this.listBuffer) {
      this.listBuffer.push(conversationId);
      return;
    }
    this.conversations.update((list) => list.filter((c) => c.id !== conversationId));
  }

  /** Inserts or updates a conversation, or removes it when it no longer belongs in the list. */
  private putInList(conversation: ConversationView): void {
    const others = this.conversations().filter((c) => c.id !== conversation.id);
    if (!staysInList(conversation, this.role(), this.memberId())) {
      this.conversations.set(others);
      return;
    }
    this.conversations.set([withReadState(conversation, this.selectedConversationId()), ...others]);
  }
}
