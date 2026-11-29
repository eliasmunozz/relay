import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  ConversationEvent,
  ConversationView,
  MessageView,
  ProblemDetail,
  Role,
} from '../api/models';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { SessionState } from '../api/session-state';
import { conversation, message } from '../testing/inbox-fixtures';
import { panelSession } from '../testing/session-fixtures';
import { oneCompanyStructure, twoCompanyStructure } from '../testing/structure-fixtures';
import { ACTION_FAILED_MESSAGE, GONE_NOTICE, InboxStore, MEMBER_EVENTS } from './inbox.store';

// Every event reaches the member's own queue; the names say which area the test means
const VENTAS_TOPIC = MEMBER_EVENTS;
const SOPORTE_TOPIC = MEMBER_EVENTS;

/** Records the subscriptions and delivers events to them, as the socket would. */
class FakeRealtime {
  readonly connect = vi.fn();
  readonly disconnect = vi.fn();
  private readonly handlers = new Map<string, Set<(payload: unknown) => void>>();
  private readonly reconnectListeners = new Set<() => void>();

  subscribe(destination: string, handler: (payload: unknown) => void): () => void {
    const set = this.handlers.get(destination) ?? new Set<(payload: unknown) => void>();
    set.add(handler);
    this.handlers.set(destination, set);
    return () => {
      set.delete(handler);
      if (set.size === 0) {
        this.handlers.delete(destination);
      }
    };
  }

  onReconnect(listener: () => void): () => void {
    this.reconnectListeners.add(listener);
    return () => {
      this.reconnectListeners.delete(listener);
    };
  }

  destinations(): string[] {
    return [...this.handlers.keys()].sort();
  }

  emit(
    destination: string,
    conversationData: ConversationView,
    messageData: MessageView | null = null,
  ): void {
    const event: ConversationEvent = {
      type: messageData ? 'message' : 'conversation',
      conversationId: conversationData.id,
      message: messageData,
      conversation: conversationData,
    };
    this.deliver(destination, event);
  }

  emitGone(conversationId: string): void {
    this.deliver(MEMBER_EVENTS, {
      type: 'gone',
      conversationId,
      message: null,
      conversation: null,
    });
  }

  private deliver(destination: string, event: ConversationEvent): void {
    for (const handler of [...(this.handlers.get(destination) ?? [])]) {
      handler(event);
    }
  }

  reconnect(): void {
    for (const listener of [...this.reconnectListeners]) {
      listener();
    }
  }
}

/** An error answer of the server, as the HTTP client reports it. */
function httpError(status: number, body: ProblemDetail = {}): HttpErrorResponse {
  return new HttpErrorResponse({ status, error: body });
}

/** A conversation taken by the given member. */
function assignedTo(id: string, memberId: string, name: string): ConversationView {
  return conversation({
    id,
    status: 'ASSIGNED',
    assignedMemberId: memberId,
    assignedMemberName: name,
  });
}

class FakeApi {
  list: ConversationView[] = [];
  messagesById: Record<string, MessageView[]> = {};

  readonly structure = vi.fn(() => of(oneCompanyStructure()));
  readonly conversations = vi.fn(() => of(this.list));
  readonly conversation = vi.fn((id: string) => of(this.find(id)));
  readonly messages = vi.fn((id: string, after?: string) => {
    const all = this.messagesById[id] ?? [];
    const index = after ? all.findIndex((m) => m.id === after) : -1;
    return of(index >= 0 ? all.slice(index + 1) : all);
  });
  readonly reply = vi.fn((id: string, body: string) =>
    of(message({ id: 'msg-reply', conversationId: id, senderType: 'MEMBER', body })),
  );
  readonly markRead = vi.fn(() => of(undefined));
  readonly take = vi.fn((id: string) => of(assignedTo(id, 'member-ana', 'Ana Pérez')));
  readonly release = vi.fn((id: string) => of(conversation({ id })));
  readonly close = vi.fn((id: string) =>
    of(
      conversation({
        id,
        status: 'CLOSED',
        assignedMemberId: 'member-ana',
        assignedMemberName: 'Ana Pérez',
        closedAt: '2026-10-17T16:00:00Z',
      }),
    ),
  );
  readonly reassign = vi.fn((id: string, memberId: string) =>
    of(assignedTo(id, memberId, 'Luis Soto')),
  );

  private find(id: string): ConversationView {
    const found = this.list.find((c) => c.id === id);
    if (!found) {
      throw new Error(`no conversation ${id}`);
    }
    return found;
  }
}

describe('InboxStore', () => {
  let api: FakeApi;
  let realtime: FakeRealtime;
  let store: InboxStore | undefined;

  /** Configures the test module once per test; use setRole to change the member's role. */
  function setUp(role: Role = 'AGENT'): InboxStore {
    api = new FakeApi();
    realtime = new FakeRealtime();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: PanelApi, useValue: api },
        { provide: RealtimeClient, useValue: realtime },
      ],
    });
    setRole(role);
    store = TestBed.inject(InboxStore);
    return store;
  }

  function setRole(role: Role): void {
    TestBed.inject(SessionState).setSession(panelSession('READY', { role }));
  }

  /** Two conversations: one waiting, one taken by the member (Ana, from panelSession). */
  function twoConversations(): void {
    api.list = [
      conversation({ id: 'conv-1', lastMessageAt: '2026-10-17T14:52:00Z' }),
      conversation({
        id: 'conv-2',
        status: 'ASSIGNED',
        assignedMemberId: 'member-ana',
        assignedMemberName: 'Ana Pérez',
        teamId: 't-soporte',
        contact: { id: 'contact-2', name: 'Lucía Mendoza', email: null, rut: null },
        unread: 2,
        lastMessageAt: '2026-10-17T15:10:00Z',
        lastMessage: message({ id: 'msg-2', conversationId: 'conv-2' }),
      }),
    ];
    api.messagesById = {
      'conv-1': [message({ id: 'msg-1', conversationId: 'conv-1' })],
      'conv-2': [
        message({ id: 'msg-1', conversationId: 'conv-2', createdAt: '2026-10-17T15:00:00Z' }),
        message({ id: 'msg-2', conversationId: 'conv-2', createdAt: '2026-10-17T15:10:00Z' }),
      ],
    };
  }

  function takenBy(
    id: string,
    memberId: string,
    name: string,
    teamId = 't-ventas',
  ): ConversationView {
    return conversation({
      id,
      teamId,
      status: 'ASSIGNED',
      assignedMemberId: memberId,
      assignedMemberName: name,
    });
  }

  beforeEach(() => {
    store = undefined;
  });

  afterEach(() => {
    store?.stop();
  });

  describe('loading', () => {
    it('reads the structure and the conversations, then goes live on the member queue', () => {
      const inbox = setUp('AGENT');
      twoConversations();

      inbox.start();

      expect(realtime.connect).toHaveBeenCalled();
      expect(inbox.status()).toBe('ready');
      expect(inbox.organizationName()).toBe('Empresa Norte');
      expect(realtime.destinations()).toEqual([MEMBER_EVENTS]);
      expect(inbox.waitingBySite()).toEqual({ 'site-norte': 1 });
      expect(inbox.tabCounts()).toEqual({ waiting: 1, ai: 0, mine: 1, all: 2 });
    });

    it('groups the sites by company only when there are several companies', () => {
      const inbox = setUp('OWNER');
      api.structure.mockReturnValue(of(twoCompanyStructure()));

      inbox.start();

      expect(inbox.multiCompany()).toBe(true);
      expect(inbox.companies().map((c) => c.name)).toEqual(['Empresa Norte', 'Empresa Sur']);
      expect(inbox.sitesById()['site-sur']?.name).toBe('Tienda Sur');
    });

    it('shows the error state when the list cannot be read', () => {
      const inbox = setUp();
      api.conversations.mockReturnValueOnce(throwError(() => new Error('down')));

      inbox.start();

      expect(inbox.status()).toBe('error');
    });
  });

  describe('tabs and filters', () => {
    it('shows the waiting ones, the ones taken by me and all of them, newest activity first', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();

      inbox.selectTab('waiting');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual(['conv-1']);

      inbox.selectTab('mine');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual(['conv-2']);

      inbox.selectTab('all');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual(['conv-2', 'conv-1']);
    });

    it('filters by area and by the search text, which matches the contact name', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectTab('all');

      inbox.selectArea('t-soporte');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual(['conv-2']);

      inbox.selectArea(null);
      inbox.setQuery('  camila ');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual(['conv-1']);
    });
  });

  describe('list updates', () => {
    it('removes a conversation an agent sees taken by someone else', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();

      realtime.emit(SOPORTE_TOPIC, takenBy('conv-2', 'member-luis', 'Luis Soto', 't-soporte'));

      expect(inbox.conversations().map((c) => c.id)).toEqual(['conv-1']);
    });

    it('keeps a conversation taken by someone else for an owner', () => {
      const inbox = setUp('OWNER');
      twoConversations();
      inbox.start();

      realtime.emit(SOPORTE_TOPIC, takenBy('conv-2', 'member-luis', 'Luis Soto', 't-soporte'));

      expect(inbox.conversations().map((c) => c.id)).toEqual(['conv-2', 'conv-1']);
      expect(inbox.conversations()[0]?.assignedMemberName).toBe('Luis Soto');
    });

    it('adds a new waiting conversation and removes a closed one', () => {
      const inbox = setUp('OWNER');
      twoConversations();
      inbox.start();

      realtime.emit(VENTAS_TOPIC, conversation({ id: 'conv-9' }));
      expect(inbox.conversations().map((c) => c.id)).toContain('conv-9');

      realtime.emit(
        SOPORTE_TOPIC,
        conversation({
          id: 'conv-2',
          teamId: 't-soporte',
          status: 'CLOSED',
          closedAt: '2026-10-17T16:00:00Z',
        }),
      );
      expect(inbox.conversations().map((c) => c.id)).not.toContain('conv-2');
    });

    it('applies the events that arrive while the list loads after the snapshot', () => {
      const inbox = setUp('OWNER');
      const snapshot = new Subject<ConversationView[]>();
      api.conversations.mockReturnValueOnce(snapshot);

      inbox.start();
      realtime.emit(
        VENTAS_TOPIC,
        conversation({ id: 'conv-1', status: 'CLOSED', closedAt: '2026-10-17T16:00:00Z' }),
      );
      snapshot.next([conversation({ id: 'conv-1' })]);
      snapshot.complete();

      expect(inbox.conversations()).toEqual([]);
    });
  });

  describe('open conversation', () => {
    it('loads the messages of the selected conversation', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();

      inbox.selectConversation('conv-1');
      expect(inbox.messages().map((m) => m.id)).toEqual(['msg-1']);

      inbox.selectConversation('conv-2');
      expect(inbox.selectedConversationId()).toBe('conv-2');
      expect(realtime.destinations()).toEqual([MEMBER_EVENTS]);
    });

    it('drops a conversation that is gone, and closes it when it was open', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');

      realtime.emitGone('conv-1');

      expect(inbox.conversations().map((c) => c.id)).not.toContain('conv-1');
      expect(inbox.selectedConversationId()).toBeNull();
      expect(inbox.messages()).toEqual([]);
      expect(inbox.notice()).toBe(GONE_NOTICE);
    });

    it('clears the notice when another conversation is picked', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      realtime.emitGone('conv-1');

      inbox.selectConversation('conv-2');

      expect(inbox.notice()).toBeNull();
    });

    it('appends a message once when the reply and the socket both deliver it', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');

      inbox.reply('conv-1', 'Hola').subscribe();
      realtime.emit(
        MEMBER_EVENTS,
        takenBy('conv-1', 'member-ana', 'Ana Pérez'),
        message({ id: 'msg-reply', conversationId: 'conv-1', senderType: 'MEMBER', body: 'Hola' }),
      );

      expect(inbox.messages().map((m) => m.id)).toEqual(['msg-1', 'msg-reply']);
    });

    it('marks the conversation read when a visitor message arrives while it is open', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      api.markRead.mockClear();

      realtime.emit(
        MEMBER_EVENTS,
        conversation({ id: 'conv-1' }),
        message({ id: 'msg-3', conversationId: 'conv-1', senderType: 'CONTACT' }),
      );
      expect(api.markRead).toHaveBeenCalledWith('conv-1', 'msg-3');

      api.markRead.mockClear();
      realtime.emit(
        MEMBER_EVENTS,
        conversation({ id: 'conv-1' }),
        message({ id: 'msg-4', conversationId: 'conv-1', senderType: 'MEMBER' }),
      );
      expect(api.markRead).not.toHaveBeenCalled();
    });

    it('marks the conversation read on open only when it has unread messages', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();

      inbox.selectConversation('conv-1');
      expect(api.markRead).not.toHaveBeenCalled();

      inbox.selectConversation('conv-2');
      expect(api.markRead).toHaveBeenCalledWith('conv-2', 'msg-2');
      expect(inbox.conversations().find((c) => c.id === 'conv-2')?.unread).toBe(0);
    });

    it('catches up after a reconnect: reloads the list and asks for the messages after the last one', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-2');
      api.messagesById['conv-2'] = [
        ...api.messagesById['conv-2'],
        message({ id: 'msg-3', conversationId: 'conv-2', createdAt: '2026-10-17T15:20:00Z' }),
      ];

      realtime.reconnect();

      expect(api.conversations).toHaveBeenCalledTimes(2);
      expect(api.messages).toHaveBeenLastCalledWith('conv-2', 'msg-2');
      expect(inbox.messages().map((m) => m.id)).toEqual(['msg-1', 'msg-2', 'msg-3']);
    });

    it('locks the reply box for an agent when someone else takes the conversation, and not for an owner', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-2');
      expect(inbox.canReply()).toBe(true);

      realtime.emit(MEMBER_EVENTS, takenBy('conv-2', 'member-luis', 'Luis Soto', 't-soporte'));
      expect(inbox.canReply()).toBe(false);
      expect(inbox.replyLock()).toBe('Esta conversación la atiende otra persona.');

      setRole('OWNER');
      inbox.start();
      inbox.selectConversation('conv-2');
      realtime.emit(MEMBER_EVENTS, takenBy('conv-2', 'member-luis', 'Luis Soto', 't-soporte'));
      expect(inbox.canReply()).toBe(true);
    });
  });

  describe('queue actions', () => {
    it("take applies the result: the conversation becomes the member's and stays open", () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      expect(inbox.canReply()).toBe(true);

      inbox.take('conv-1').subscribe();

      expect(api.take).toHaveBeenCalledWith('conv-1');
      expect(inbox.selectedConversationId()).toBe('conv-1');
      expect(inbox.openConversation()?.status).toBe('ASSIGNED');
      expect(inbox.openConversation()?.assignedMemberId).toBe('member-ana');
      expect(inbox.canReply()).toBe(true);
      inbox.selectTab('waiting');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual([]);
      inbox.selectTab('mine');
      expect(inbox.visibleConversations().map((c) => c.id)).toEqual(['conv-2', 'conv-1']);
    });

    it('applies the same result again when the socket event arrives later', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      inbox.take('conv-1').subscribe();

      realtime.emit(
        MEMBER_EVENTS,
        assignedTo('conv-1', 'member-ana', 'Ana Pérez'),
        message({
          id: 'msg-system',
          conversationId: 'conv-1',
          senderType: 'SYSTEM',
          body: 'Ana Pérez tomó la conversación.',
        }),
      );

      expect(inbox.messages().map((m) => m.id)).toEqual(['msg-1', 'msg-system']);
      expect(inbox.conversations().filter((c) => c.id === 'conv-1')).toHaveLength(1);
    });

    it('keeps the pending action while the request runs', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      const answer = new Subject<ConversationView>();
      api.take.mockReturnValueOnce(answer);

      inbox.take('conv-1').subscribe();
      expect(inbox.pendingAction()).toEqual({ kind: 'take', conversationId: 'conv-1' });

      answer.next(assignedTo('conv-1', 'member-ana', 'Ana Pérez'));
      answer.complete();
      expect(inbox.pendingAction()).toBeNull();
    });

    it('a close by the member keeps the view open as closed, and the gone event that follows is no notice', () => {
      const inbox = setUp('OWNER');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-2');

      inbox.close('conv-2').subscribe();
      expect(inbox.conversations().map((c) => c.id)).not.toContain('conv-2');
      expect(inbox.openConversation()?.status).toBe('CLOSED');
      expect(inbox.canReply()).toBe(false);

      realtime.emitGone('conv-2');

      expect(inbox.selectedConversationId()).toBe('conv-2');
      expect(inbox.openConversation()?.status).toBe('CLOSED');
      expect(inbox.notice()).toBeNull();
    });

    it('reassigning by an agent moves the conversation away: the view shows the new holder and stays', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-2');

      inbox.reassign('conv-2', 'member-luis').subscribe();

      expect(api.reassign).toHaveBeenCalledWith('conv-2', 'member-luis');
      expect(inbox.openConversation()?.assignedMemberName).toBe('Luis Soto');
      expect(inbox.replyLock()).toBe('Esta conversación la atiende otra persona.');
      expect(inbox.conversations().map((c) => c.id)).not.toContain('conv-2');

      realtime.emitGone('conv-2');
      expect(inbox.selectedConversationId()).toBe('conv-2');
      expect(inbox.notice()).toBeNull();
    });

    it('a conflict shows the server detail and reloads the open conversation', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      // A colleague took it first: the server now has it, and refuses the take
      api.list = api.list.map((c) =>
        c.id === 'conv-1' ? assignedTo('conv-1', 'member-luis', 'Luis Soto') : c,
      );
      api.take.mockReturnValueOnce(
        throwError(() =>
          httpError(409, {
            title: 'Ya cambió',
            detail: 'Otro ejecutivo ya la tomó o la movió. Revisa la bandeja.',
          }),
        ),
      );
      api.conversation.mockClear();

      const failures = vi.fn();
      inbox.take('conv-1').subscribe({ error: failures });

      expect(failures).not.toHaveBeenCalled();
      expect(inbox.actionError()).toBe('Otro ejecutivo ya la tomó o la movió. Revisa la bandeja.');
      expect(api.conversation).toHaveBeenCalledWith('conv-1');
      expect(inbox.selectedConversationId()).toBe('conv-1');
      expect(inbox.openConversation()?.assignedMemberName).toBe('Luis Soto');
      expect(inbox.conversations().map((c) => c.id)).not.toContain('conv-1');
      expect(inbox.pendingAction()).toBeNull();
    });

    it('a missing conversation (404) leaves the list, closes the view and says so', () => {
      const inbox = setUp('OWNER');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      api.release.mockReturnValueOnce(throwError(() => httpError(404, { title: 'No encontrada' })));

      const failures = vi.fn();
      inbox.release('conv-1').subscribe({ error: failures });

      expect(failures).not.toHaveBeenCalled();
      expect(inbox.conversations().map((c) => c.id)).not.toContain('conv-1');
      expect(inbox.selectedConversationId()).toBeNull();
      expect(inbox.openConversation()).toBeNull();
      expect(inbox.messages()).toEqual([]);
      expect(inbox.notice()).toBe(GONE_NOTICE);
      expect(inbox.actionError()).toBeNull();
    });

    it('other errors reach the caller, and the store shows the generic message only when asked', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');
      api.take.mockReturnValueOnce(throwError(() => httpError(500)));

      const failures = vi.fn();
      inbox.take('conv-1').subscribe({ error: failures });

      expect(failures).toHaveBeenCalledOnce();
      expect(inbox.actionError()).toBeNull();
      expect(inbox.selectedConversationId()).toBe('conv-1');

      inbox.reportActionFailure();
      expect(inbox.actionError()).toBe(ACTION_FAILED_MESSAGE);
    });

    it('does nothing until subscribed', () => {
      const inbox = setUp('AGENT');
      twoConversations();
      inbox.start();
      inbox.selectConversation('conv-1');

      inbox.take('conv-1');

      expect(api.take).not.toHaveBeenCalled();
      expect(inbox.pendingAction()).toBeNull();
    });
  });
});
