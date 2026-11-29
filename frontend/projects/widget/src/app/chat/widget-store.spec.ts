import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  SenderType,
  StartedConversation,
  TeamAvailability,
  VisitorConversation,
  VisitorMessage,
  WidgetChannel,
} from '../api/models';
import { visitorTokenInterceptor } from '../api/visitor-token.interceptor';
import { HostBridge } from '../core/host-bridge';
import { StartForm } from '../core/validation';
import { RealtimeHandlers, RealtimeService } from '../realtime/realtime.service';
import {
  ASSISTANT_TYPING_TIMEOUT_MS,
  AVAILABILITY_REFRESH_MS,
  PERSON_REQUEST_WAIT_MS,
  WidgetStore,
} from './widget-store';

const KEY = 'pk_abcdefghijklmnopqrstuvwxyz';
const TOKEN_STORAGE_KEY = `relay.token.${KEY}`;
const CHANNEL_URL = `/api/widget/channels/${KEY}`;
const CONVERSATIONS_URL = '/api/widget/conversations';
const MESSAGES_URL = '/api/widget/conversations/c-1/messages';
const READ_URL = '/api/widget/conversations/c-1/read';

const CHANNEL: WidgetChannel = {
  name: 'Tienda Demo',
  welcomeMessage: 'Hola, ¿en qué te ayudamos?',
  nameField: 'REQUIRED',
  emailField: 'OPTIONAL',
  rutField: 'OPTIONAL',
  teams: [
    { id: 't-ventas', name: 'Ventas', status: 'AVAILABLE', assistantName: null },
    { id: 't-postventa', name: 'Postventa', status: 'AVAILABLE', assistantName: null },
  ],
};

/** One area per availability, to check the labels, the notices and the waiting text. */
const AREAS_CHANNEL: WidgetChannel = {
  ...CHANNEL,
  teams: [
    { id: 't-ventas', name: 'Ventas', status: 'AVAILABLE', assistantName: null },
    { id: 't-postventa', name: 'Postventa', status: 'CLOSED', assistantName: null },
    { id: 't-reclamos', name: 'Reclamos', status: 'NO_AGENTS', assistantName: null },
  ],
};

const FORM: StartForm = {
  teamId: 't-ventas',
  name: 'Camila',
  email: '',
  rut: '',
  message: 'Hola, tengo una duda',
};

function conversation(
  id: string,
  status: VisitorConversation['status'],
  unread = 0,
  teamId = 't-ventas',
): VisitorConversation {
  const teamName = teamId === 't-ventas' ? 'Ventas' : 'Otra área';
  return { id, teamId, teamName, status, createdAt: '2026-10-17T09:00:00Z', unread };
}

function message(id: string, senderType: SenderType, conversationId = 'c-1'): VisitorMessage {
  return {
    id,
    conversationId,
    senderType,
    senderName: senderType === 'MEMBER' ? 'Lucía' : null,
    body: `texto ${id}`,
    createdAt: '2026-10-17T10:00:00Z',
  };
}

/** Records the handlers the store registers, so a test can play the server's part. */
class FakeRealtime {
  handlers: RealtimeHandlers | null = null;
  readonly connect = vi.fn((handlers: RealtimeHandlers) => {
    this.handlers = handlers;
  });
  readonly disconnect = vi.fn(() => {
    this.handlers = null;
  });
}

/** The loader side: the panel open state is set by the test, and the store's calls are recorded. */
class FakeHostBridge {
  readonly open = signal(true);
  readonly embedded = true;
  readonly ready = vi.fn();
  readonly unread = vi.fn();
  readonly close = vi.fn();
}

function setVisibility(state: 'visible' | 'hidden'): void {
  Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => state });
}

const NO_CONTENT = { status: 204, statusText: 'No Content' };

describe('WidgetStore', () => {
  let store: WidgetStore;
  let http: HttpTestingController;
  let realtime: FakeRealtime;
  let bridge: FakeHostBridge;

  beforeEach(() => {
    localStorage.clear();
    setVisibility('visible');
    realtime = new FakeRealtime();
    bridge = new FakeHostBridge();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([visitorTokenInterceptor])),
        provideHttpClientTesting(),
        { provide: RealtimeService, useValue: realtime },
        { provide: HostBridge, useValue: bridge },
      ],
    });
    store = TestBed.inject(WidgetStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    localStorage.clear();
    Reflect.deleteProperty(document, 'visibilityState');
  });

  /** Lets the store continue after the last answer and returns the request it made next. */
  async function expectRequest(method: string, url: string): Promise<TestRequest> {
    await new Promise<void>((resolve) => setTimeout(resolve));
    return http.expectOne((req) => req.method === method && req.urlWithParams === url);
  }

  async function bootWithoutToken(channel: WidgetChannel = CHANNEL): Promise<void> {
    const booting = store.boot(KEY);
    (await expectRequest('GET', CHANNEL_URL)).flush(channel);
    await booting;
  }

  /** Boots with a stored token and an answer for the channel and the conversation list. */
  function bootWithToken(token = 'visitor-token'): Promise<void> {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
    return store.boot(KEY);
  }

  it('shows the unavailable notice for a malformed key without calling the server', async () => {
    await store.boot(null);

    expect(store.phase()).toBe('unavailable');
    expect(store.unavailableMessage()).toBe('Este chat no está disponible.');
    http.expectNone(() => true);
  });

  it('shows the unavailable notice when the channel does not exist', async () => {
    const booting = store.boot(KEY);
    (await expectRequest('GET', CHANNEL_URL)).flush(
      { status: 404, detail: 'Este chat no está disponible.' },
      { status: 404, statusText: 'Not Found' },
    );
    await booting;

    expect(store.phase()).toBe('unavailable');
    expect(store.unavailableMessage()).toBe('Este chat no está disponible.');
    expect(store.channel()).toBeNull();
  });

  it('goes to the start screen when there is no token', async () => {
    await bootWithoutToken();

    expect(store.phase()).toBe('start');
    expect(store.channel()?.teams.length).toBe(2);
    http.expectNone(() => true);
  });

  it('opens the open conversation with the stored token in a header, never in the URL', async () => {
    const booting = bootWithToken();
    const channelRequest = await expectRequest('GET', CHANNEL_URL);
    expect(channelRequest.request.headers.get('X-Visitor-Token')).toBe('visitor-token');
    channelRequest.flush(CHANNEL);

    (await expectRequest('GET', CONVERSATIONS_URL)).flush([
      conversation('c-1', 'WAITING'),
      conversation('c-0', 'CLOSED'),
    ]);
    (await expectRequest('GET', MESSAGES_URL)).flush([message('m-1', 'MEMBER')]);
    (await expectRequest('POST', READ_URL)).flush(null, NO_CONTENT);
    await booting;

    expect(store.phase()).toBe('chat');
    expect(store.status()).toBe('WAITING');
    expect(store.messages().map((m) => m.id)).toEqual(['m-1']);
    expect(store.assigneeName()).toBe('Lucía');
    expect(realtime.connect).toHaveBeenCalledWith(
      expect.objectContaining({ conversationId: 'c-1', token: 'visitor-token' }),
    );
  });

  it('forgets the token and goes to the start screen when the list answers 401', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush(
      { status: 401, title: 'No autorizado' },
      { status: 401, statusText: 'Unauthorized' },
    );
    await booting;

    expect(store.phase()).toBe('start');
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBeNull();
    expect(realtime.connect).not.toHaveBeenCalled();
  });

  it('shows a closed conversation without a socket, and writing in it reopens it', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'CLOSED')]);
    (await expectRequest('GET', MESSAGES_URL)).flush([message('m-1', 'SYSTEM')]);
    await booting;

    expect(store.phase()).toBe('chat');
    expect(store.status()).toBe('CLOSED');
    expect(realtime.connect).not.toHaveBeenCalled();

    const sending = store.send('  ¿Sigo aquí?  ');
    const post = await expectRequest('POST', MESSAGES_URL);
    expect(post.request.body).toEqual({ body: '¿Sigo aquí?' });
    post.flush(message('m-2', 'CONTACT'), { status: 201, statusText: 'Created' });

    expect(await sending).toBe(true);
    expect(store.status()).toBe('WAITING');
    expect(store.messages().map((m) => m.id)).toEqual(['m-1', 'm-2']);
    expect(realtime.connect).toHaveBeenCalledWith(
      expect.objectContaining({ conversationId: 'c-1' }),
    );
  });

  it('returns to the start screen from a closed conversation and keeps the token', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'CLOSED')]);
    (await expectRequest('GET', MESSAGES_URL)).flush([]);
    await booting;

    store.startNewConversation();

    expect(store.phase()).toBe('start');
    expect(store.conversation()).toBeNull();
    expect(realtime.disconnect).toHaveBeenCalled();
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBe('visitor-token');
  });

  it('catches up after every (re)connect and dedupes what arrives twice', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'WAITING')]);
    (await expectRequest('GET', MESSAGES_URL)).flush([message('m-1', 'MEMBER')]);
    (await expectRequest('POST', READ_URL)).flush(null, NO_CONTENT);
    await booting;

    const handlers = realtime.handlers as RealtimeHandlers;
    handlers.onConnect();
    const catchUp = await expectRequest('GET', `${MESSAGES_URL}?after=m-1`);
    catchUp.flush([message('m-2', 'MEMBER')]);
    (await expectRequest('POST', READ_URL)).flush(null, NO_CONTENT);

    expect(store.messages().map((m) => m.id)).toEqual(['m-1', 'm-2']);

    // The same message comes again from the socket: nothing changes and nothing is marked read twice.
    handlers.onEvent({ type: 'message', message: message('m-2', 'MEMBER'), status: 'WAITING' });
    expect(store.messages().length).toBe(2);

    handlers.onEvent({ type: 'message', message: message('m-3', 'CONTACT'), status: 'WAITING' });
    expect(store.messages().map((m) => m.id)).toEqual(['m-1', 'm-2', 'm-3']);

    // Another conversation's message is ignored.
    handlers.onEvent({
      type: 'message',
      message: message('m-9', 'MEMBER', 'c-9'),
      status: 'WAITING',
    });
    expect(store.messages().length).toBe(3);

    handlers.onEvent({ type: 'conversation', message: null, status: 'ASSIGNED' });
    expect(store.status()).toBe('ASSIGNED');
    expect(store.assigneeName()).toBe('Lucía');

    handlers.onEvent({ type: 'conversation', message: null, status: 'CLOSED' });
    expect(store.status()).toBe('CLOSED');
    expect(realtime.disconnect).toHaveBeenCalled();
  });

  it('forgets the token when the socket reports an invalid token', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'WAITING')]);
    (await expectRequest('GET', MESSAGES_URL)).flush([]);
    await booting;

    realtime.handlers?.onUnauthorized();

    expect(store.phase()).toBe('start');
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBeNull();
  });

  it('does not mark a member message as read while the document is hidden', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'WAITING')]);
    (await expectRequest('GET', MESSAGES_URL)).flush([]);
    await booting;

    setVisibility('hidden');
    realtime.handlers?.onEvent({
      type: 'message',
      message: message('m-1', 'MEMBER'),
      status: 'WAITING',
    });
    http.expectNone(() => true);

    setVisibility('visible');
    store.markReadIfVisible();
    (await expectRequest('POST', READ_URL)).flush(null, NO_CONTENT);
  });

  describe('unread messages and the panel', () => {
    /** Boots a waiting conversation with no history while the panel is closed. */
    async function bootClosed(): Promise<RealtimeHandlers> {
      bridge.open.set(false);
      const booting = bootWithToken();
      (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
      (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'WAITING')]);
      (await expectRequest('GET', MESSAGES_URL)).flush([]);
      await booting;
      return realtime.handlers as RealtimeHandlers;
    }

    it('counts the member messages that arrive while the panel is closed, once each', async () => {
      const handlers = await bootClosed();

      handlers.onEvent({ type: 'message', message: message('m-1', 'MEMBER'), status: 'WAITING' });
      handlers.onEvent({ type: 'message', message: message('m-2', 'CONTACT'), status: 'WAITING' });
      handlers.onEvent({ type: 'message', message: message('m-1', 'MEMBER'), status: 'WAITING' });

      expect(store.unseenCount()).toBe(1);
      expect(bridge.unread).toHaveBeenCalledTimes(1);
      expect(bridge.unread).toHaveBeenLastCalledWith(1);

      handlers.onEvent({ type: 'message', message: message('m-3', 'MEMBER'), status: 'WAITING' });

      expect(store.unseenCount()).toBe(2);
      expect(bridge.unread).toHaveBeenLastCalledWith(2);
    });

    it('starts from the unread count the server keeps from earlier visits', async () => {
      bridge.open.set(false);
      const booting = bootWithToken();
      (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
      (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'ASSIGNED', 2)]);
      (await expectRequest('GET', MESSAGES_URL)).flush([
        message('m-1', 'MEMBER'),
        message('m-2', 'MEMBER'),
      ]);
      await booting;

      expect(store.unseenCount()).toBe(2);
      expect(bridge.unread).toHaveBeenLastCalledWith(2);
      http.expectNone(() => true);
    });

    it('does not mark anything read while the panel is closed', async () => {
      const handlers = await bootClosed();

      handlers.onEvent({ type: 'message', message: message('m-1', 'MEMBER'), status: 'WAITING' });
      store.markReadIfVisible();

      http.expectNone(() => true);
    });

    it('clears the count and marks the newest member message read when the panel opens', async () => {
      const handlers = await bootClosed();
      handlers.onEvent({ type: 'message', message: message('m-1', 'MEMBER'), status: 'WAITING' });
      handlers.onEvent({ type: 'message', message: message('m-2', 'MEMBER'), status: 'WAITING' });

      bridge.open.set(true);
      TestBed.flushEffects();

      expect(store.unseenCount()).toBe(0);
      expect(bridge.unread).toHaveBeenLastCalledWith(0);
      const read = await expectRequest('POST', READ_URL);
      expect(read.request.body).toEqual({ messageId: 'm-2' });
      read.flush(null, NO_CONTENT);
    });

    it('does not count messages that arrive while the panel is open', async () => {
      await bootClosed();
      bridge.open.set(true);
      TestBed.flushEffects();
      const handlers = realtime.handlers as RealtimeHandlers;
      bridge.unread.mockClear();

      handlers.onEvent({ type: 'message', message: message('m-1', 'MEMBER'), status: 'WAITING' });

      expect(store.unseenCount()).toBe(0);
      expect(bridge.unread).not.toHaveBeenCalled();
      (await expectRequest('POST', READ_URL)).flush(null, NO_CONTENT);
    });
  });

  it('does not send the form when a field is invalid, and reports every error at once', async () => {
    await bootWithoutToken();

    await store.start({ ...FORM, teamId: '', name: ' ', message: '' });

    expect(store.startErrors()).toEqual({
      teamId: 'Elige un área.',
      name: 'Escribe tu nombre.',
      message: 'Escribe un mensaje.',
    });
    http.expectNone(() => true);
  });

  it('starts the conversation: sends only the visible fields, stores the token and opens the chat', async () => {
    await bootWithoutToken();

    const starting = store.start({ ...FORM, rut: '11.111.111-1' });
    const post = await expectRequest('POST', '/api/widget/conversations');
    expect(post.request.body).toEqual({
      publicKey: KEY,
      teamId: 't-ventas',
      name: 'Camila',
      rut: '11111111-1',
      message: 'Hola, tengo una duda',
    });
    post.flush(
      {
        token: 'new-token',
        conversation: conversation('c-1', 'WAITING'),
        messages: [message('m-1', 'CONTACT')],
      } satisfies StartedConversation,
      { status: 201, statusText: 'Created' },
    );
    await starting;

    expect(store.phase()).toBe('chat');
    expect(store.openedFromStart()).toBe(true);
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBe('new-token');
    expect(realtime.connect).toHaveBeenCalledWith(
      expect.objectContaining({ conversationId: 'c-1', token: 'new-token' }),
    );
  });

  it('shows the server field errors of a 400 on the start screen', async () => {
    await bootWithoutToken();

    const starting = store.start(FORM);
    (await expectRequest('POST', '/api/widget/conversations')).flush(
      {
        status: 400,
        title: 'Solicitud inválida',
        errors: { email: 'Este correo no se puede usar.' },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await starting;

    expect(store.phase()).toBe('start');
    expect(store.startErrors()).toEqual({ email: 'Este correo no se puede usar.' });
    expect(store.startNotice()).toBeNull();
  });

  it('shows a notice when the server limits the start calls', async () => {
    await bootWithoutToken();

    const starting = store.start(FORM);
    (await expectRequest('POST', '/api/widget/conversations')).flush(
      { status: 429, detail: 'Demasiados intentos.' },
      { status: 429, statusText: 'Too Many Requests' },
    );
    await starting;

    expect(store.phase()).toBe('start');
    expect(store.startNotice()).toBe(
      'Hay demasiados intentos. Espera un momento y vuelve a intentarlo.',
    );
  });

  describe('area availability', () => {
    const CLOSED_NOTICE =
      'Fuera de horario: déjanos tu mensaje y te responderemos apenas volvamos.';
    const NO_AGENTS_NOTICE =
      'En este momento no hay ejecutivos conectados. Déjanos tu mensaje y te responderemos apenas podamos.';

    /** Boots a visitor with a stored token and one open conversation in the given area. */
    async function bootChatIn(channel: WidgetChannel, teamId: string): Promise<void> {
      const booting = bootWithToken();
      (await expectRequest('GET', CHANNEL_URL)).flush(channel);
      (await expectRequest('GET', CONVERSATIONS_URL)).flush([
        conversation('c-1', 'WAITING', 0, teamId),
      ]);
      (await expectRequest('GET', MESSAGES_URL)).flush([]);
      await booting;
    }

    it('labels each area with its status, and only an available area is online', async () => {
      await bootWithoutToken(AREAS_CHANNEL);

      expect(store.areas()).toEqual([
        {
          id: 't-ventas',
          name: 'Ventas',
          status: 'AVAILABLE',
          statusLabel: 'En línea',
          online: true,
          assistantName: null,
        },
        {
          id: 't-postventa',
          name: 'Postventa',
          status: 'CLOSED',
          statusLabel: 'Fuera de horario',
          online: false,
          assistantName: null,
        },
        {
          id: 't-reclamos',
          name: 'Reclamos',
          status: 'NO_AGENTS',
          statusLabel: 'Sin ejecutivos conectados',
          online: false,
          assistantName: null,
        },
      ]);
      expect(store.soleArea()).toBeNull();
    });

    it('shows the notice of the picked area only, and none before a pick', async () => {
      await bootWithoutToken(AREAS_CHANNEL);
      expect(store.selectedTeamId()).toBe('');
      expect(store.areaNotice()).toBeNull();

      store.selectTeam('t-postventa');
      expect(store.areaNotice()).toBe(CLOSED_NOTICE);

      store.selectTeam('t-reclamos');
      expect(store.areaNotice()).toBe(NO_AGENTS_NOTICE);

      store.selectTeam('t-ventas');
      expect(store.areaNotice()).toBeNull();
    });

    it('sums up the channel status in the header from its areas', async () => {
      await bootWithoutToken(AREAS_CHANNEL);
      expect(store.channelStatus()).toEqual({ tone: 'online', label: 'En línea' });
    });

    it('says when every area is closed and when nobody is connected', async () => {
      await bootWithoutToken({
        ...CHANNEL,
        teams: [
          { id: 't-ventas', name: 'Ventas', status: 'CLOSED', assistantName: null },
          { id: 't-postventa', name: 'Postventa', status: 'CLOSED', assistantName: null },
        ],
      });
      expect(store.channelStatus()).toEqual({ tone: 'closed', label: 'Fuera de horario' });

      store.channel.set({
        ...CHANNEL,
        teams: [
          { id: 't-ventas', name: 'Ventas', status: 'CLOSED', assistantName: null },
          { id: 't-postventa', name: 'Postventa', status: 'NO_AGENTS', assistantName: null },
        ],
      });
      expect(store.channelStatus()).toEqual({
        tone: 'away',
        label: 'Te responderemos apenas podamos',
      });
    });

    it('selects the only area from the start and shows its status and notice', async () => {
      await bootWithoutToken({
        ...CHANNEL,
        teams: [{ id: 't-solo', name: 'Solo', status: 'CLOSED', assistantName: null }],
      });

      expect(store.selectedTeamId()).toBe('t-solo');
      expect(store.soleArea()).toEqual({
        id: 't-solo',
        name: 'Solo',
        status: 'CLOSED',
        statusLabel: 'Fuera de horario',
        online: false,
        assistantName: null,
      });
      expect(store.areaNotice()).toBe(CLOSED_NOTICE);
    });

    it('shows no notice for the only area when it is available', async () => {
      await bootWithoutToken({
        ...CHANNEL,
        teams: [{ id: 't-solo', name: 'Solo', status: 'AVAILABLE', assistantName: null }],
      });

      expect(store.soleArea()?.online).toBe(true);
      expect(store.areaNotice()).toBeNull();
    });

    it('lets the visitor send to an area that is not available', async () => {
      await bootWithoutToken(AREAS_CHANNEL);
      store.selectTeam('t-postventa');

      const starting = store.start({ ...FORM, teamId: store.selectedTeamId() });
      const post = await expectRequest('POST', '/api/widget/conversations');
      expect(post.request.body).toMatchObject({ teamId: 't-postventa' });
      post.flush(
        {
          token: 'new-token',
          conversation: conversation('c-1', 'WAITING', 0, 't-postventa'),
          messages: [],
        } satisfies StartedConversation,
        { status: 201, statusText: 'Created' },
      );
      await starting;

      expect(store.phase()).toBe('chat');
      expect(store.startErrors()).toEqual({});
    });

    it('keeps the usual waiting text for an available area', async () => {
      await bootChatIn(AREAS_CHANNEL, 't-ventas');

      expect(store.status()).toBe('WAITING');
      expect(store.waitingText()).toBe('Esperando a un ejecutivo…');
    });

    it.each([
      ['t-reclamos', 'Te responderemos apenas un ejecutivo se conecte.'],
      ['t-postventa', 'Fuera de horario. Te responderemos apenas volvamos.'],
    ])('softens the waiting text for the area %s', async (teamId, text) => {
      await bootChatIn(AREAS_CHANNEL, teamId);

      expect(store.status()).toBe('WAITING');
      expect(store.waitingText()).toBe(text);
    });

    it('keeps the usual waiting text when the area is not in the channel', async () => {
      await bootChatIn(AREAS_CHANNEL, 't-otra');

      expect(store.waitingText()).toBe('Esperando a un ejecutivo…');
    });
  });

  describe('live availability', () => {
    const NOBODY: WidgetChannel = {
      ...CHANNEL,
      teams: [
        { id: 't-ventas', name: 'Ventas', status: 'NO_AGENTS', assistantName: null },
        { id: 't-postventa', name: 'Postventa', status: 'AVAILABLE', assistantName: null },
      ],
    };

    beforeEach(() => {
      // Only the interval and the clock are fake; expectRequest still waits on a real timeout
      vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] });
    });

    /** Lets the store apply the last answer. */
    const settle = (): Promise<void> => new Promise<void>((resolve) => setTimeout(resolve));

    afterEach(() => {
      bridge.open.set(false);
      TestBed.tick();
      vi.useRealTimers();
    });

    it('reads the areas again while the panel is open, and stops when it closes', async () => {
      await bootWithoutToken();
      TestBed.tick();
      // Right after the boot there is no second read
      http.expectNone(CHANNEL_URL);

      vi.advanceTimersByTime(AVAILABILITY_REFRESH_MS);
      (await expectRequest('GET', CHANNEL_URL)).flush(NOBODY);
      await settle();
      expect(store.areas().map((area) => area.status)).toEqual(['NO_AGENTS', 'AVAILABLE']);

      bridge.open.set(false);
      TestBed.tick();
      vi.advanceTimersByTime(AVAILABILITY_REFRESH_MS * 3);
      http.expectNone(CHANNEL_URL);

      // Opening again reads at once
      bridge.open.set(true);
      TestBed.tick();
      (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
      await settle();
      expect(store.areas().map((area) => area.status)).toEqual(['AVAILABLE', 'AVAILABLE']);
    });

    it('does not read while the tab is hidden', async () => {
      await bootWithoutToken();
      setVisibility('hidden');
      store.onVisibilityChange();
      TestBed.tick();

      vi.advanceTimersByTime(AVAILABILITY_REFRESH_MS * 3);
      http.expectNone(CHANNEL_URL);
    });

    it('drops a picked area that left the channel', async () => {
      await bootWithoutToken();
      store.selectTeam('t-postventa');
      TestBed.tick();

      vi.advanceTimersByTime(AVAILABILITY_REFRESH_MS);
      (await expectRequest('GET', CHANNEL_URL)).flush({ ...CHANNEL, teams: [CHANNEL.teams[0]] });
      await settle();

      expect(store.selectedTeamId()).toBe('t-ventas');
    });

    it('shows the unavailable notice when the chat goes away before the visitor writes', async () => {
      await bootWithoutToken();
      TestBed.tick();

      vi.advanceTimersByTime(AVAILABILITY_REFRESH_MS);
      (await expectRequest('GET', CHANNEL_URL)).flush(null, {
        status: 404,
        statusText: 'Not Found',
      });
      await settle();

      expect(store.phase()).toBe('unavailable');
    });
  });

  it('reads the conversation status again after a reconnect', async () => {
    const booting = bootWithToken();
    (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'WAITING')]);
    (await expectRequest('GET', MESSAGES_URL)).flush([message('m-1', 'CONTACT')]);
    await booting;

    const handlers = realtime.handlers as RealtimeHandlers;
    handlers.onConnect();
    (await expectRequest('GET', `${MESSAGES_URL}?after=m-1`)).flush([]);

    // The socket dropped and came back; meanwhile an agent took the conversation
    handlers.onConnect();
    (await expectRequest('GET', `${MESSAGES_URL}?after=m-1`)).flush([]);
    (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'ASSIGNED')]);
    await new Promise<void>((resolve) => setTimeout(resolve));

    expect(store.status()).toBe('ASSIGNED');
  });

  describe('AI assistant', () => {
    const HANDOFF_URL = '/api/widget/conversations/c-1/handoff';
    const TYPING = { type: 'typing', message: null, status: 'AI' } as const;

    function assistantMessage(id: string, name: string): VisitorMessage {
      return { ...message(id, 'AI'), senderName: name };
    }

    /** Boots a visitor whose open conversation the assistant attends, with one reply from it. */
    async function bootAi(): Promise<RealtimeHandlers> {
      const booting = bootWithToken();
      (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
      (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'AI')]);
      (await expectRequest('GET', MESSAGES_URL)).flush([assistantMessage('m-1', 'Sofía')]);
      await booting;
      return realtime.handlers as RealtimeHandlers;
    }

    afterEach(() => {
      vi.useRealTimers();
    });

    it('shows the assistant as the one attending, with its name from the last reply', async () => {
      await bootAi();

      expect(store.status()).toBe('AI');
      expect(store.isAiAttending()).toBe(true);
      expect(store.assistantName()).toBe('Sofía');
      expect(store.assistantTyping()).toBe(false);
    });

    it('shows the typing line on a typing event and hides it after 30 s without news', async () => {
      const handlers = await bootAi();
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });

      handlers.onEvent(TYPING);
      expect(store.assistantTyping()).toBe(true);

      vi.advanceTimersByTime(ASSISTANT_TYPING_TIMEOUT_MS - 1);
      expect(store.assistantTyping()).toBe(true);
      vi.advanceTimersByTime(1);
      expect(store.assistantTyping()).toBe(false);
    });

    it('restarts the typing timeout with every typing event', async () => {
      const handlers = await bootAi();
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });

      handlers.onEvent(TYPING);
      vi.advanceTimersByTime(20_000);
      handlers.onEvent(TYPING);
      vi.advanceTimersByTime(20_000);
      expect(store.assistantTyping()).toBe(true);

      vi.advanceTimersByTime(10_000);
      expect(store.assistantTyping()).toBe(false);
    });

    it('hides the typing line when a message arrives, and the reply joins the chat', async () => {
      const handlers = await bootAi();
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });

      handlers.onEvent(TYPING);
      handlers.onEvent({
        type: 'message',
        message: assistantMessage('m-2', 'Sofía'),
        status: 'AI',
      });

      expect(store.assistantTyping()).toBe(false);
      expect(store.messages().map((m) => m.id)).toEqual(['m-1', 'm-2']);
      // The timeout was cleared: nothing changes later
      vi.advanceTimersByTime(ASSISTANT_TYPING_TIMEOUT_MS);
      expect(store.assistantTyping()).toBe(false);
    });

    it('hides the typing line when the status leaves AI', async () => {
      const handlers = await bootAi();
      handlers.onEvent(TYPING);
      expect(store.assistantTyping()).toBe(true);

      handlers.onEvent({ type: 'conversation', message: null, status: 'WAITING' });

      expect(store.assistantTyping()).toBe(false);
      expect(store.isAiAttending()).toBe(false);
      expect(store.waitingText()).toBe('Esperando a un ejecutivo…');
    });

    it('asks for a person once and leaves the status to the realtime event', async () => {
      const handlers = await bootAi();

      const requesting = store.requestPerson();
      // A second press while the first is on its way sends nothing
      void store.requestPerson();
      const request = await expectRequest('POST', HANDOFF_URL);
      expect(request.request.body).toBeNull();
      expect(store.requestingPerson()).toBe(true);

      request.flush(null, NO_CONTENT);
      await requesting;

      expect(store.requestingPerson()).toBe(false);
      expect(store.personRequested()).toBe(true);
      expect(store.status()).toBe('AI');

      handlers.onEvent({ type: 'conversation', message: null, status: 'WAITING' });

      expect(store.status()).toBe('WAITING');
      expect(store.personRequested()).toBe(false);
    });

    it('keeps the button off for 10 s when the status does not change', async () => {
      await bootAi();

      const requesting = store.requestPerson();
      const request = await expectRequest('POST', HANDOFF_URL);
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      request.flush(null, NO_CONTENT);
      await requesting;

      vi.advanceTimersByTime(PERSON_REQUEST_WAIT_MS - 1);
      expect(store.personRequested()).toBe(true);
      vi.advanceTimersByTime(1);
      expect(store.personRequested()).toBe(false);
      expect(store.status()).toBe('AI');
    });

    it('shows the error when the request fails, and clears it on the next attempt', async () => {
      await bootAi();

      const failing = store.requestPerson();
      (await expectRequest('POST', HANDOFF_URL)).flush(
        { status: 500, title: 'Error' },
        { status: 500, statusText: 'Internal Server Error' },
      );
      await failing;

      expect(store.personRequestError()).toBe(
        'No pudimos avisar a una persona. Inténtalo de nuevo.',
      );
      expect(store.personRequested()).toBe(false);
      expect(store.requestingPerson()).toBe(false);
      expect(store.status()).toBe('AI');

      const retry = store.requestPerson();
      expect(store.personRequestError()).toBeNull();
      (await expectRequest('POST', HANDOFF_URL)).flush(null, NO_CONTENT);
      await retry;
      expect(store.personRequested()).toBe(true);
    });

    it('does not ask for a person when the conversation is not with the assistant', async () => {
      const booting = bootWithToken();
      (await expectRequest('GET', CHANNEL_URL)).flush(CHANNEL);
      (await expectRequest('GET', CONVERSATIONS_URL)).flush([conversation('c-1', 'WAITING')]);
      (await expectRequest('GET', MESSAGES_URL)).flush([]);
      await booting;

      await store.requestPerson();

      expect(store.personRequested()).toBe(false);
      http.expectNone(() => true);
    });

    it('names the assistant in the area notice, and the closed note when the area is closed', async () => {
      await bootWithoutToken({
        ...CHANNEL,
        teams: [
          { id: 't-ventas', name: 'Ventas', status: 'AVAILABLE', assistantName: 'Sofía' },
          { id: 't-postventa', name: 'Postventa', status: 'CLOSED', assistantName: 'Sofía' },
          { id: 't-reclamos', name: 'Reclamos', status: 'NO_AGENTS', assistantName: 'Bruno' },
        ],
      });

      store.selectTeam('t-ventas');
      expect(store.areaNotice()).toBe(
        'Te responde Sofía (IA) al instante. Puedes pedir una persona cuando quieras.',
      );

      store.selectTeam('t-postventa');
      expect(store.areaNotice()).toBe(
        'Te responde Sofía (IA) al instante. Puedes pedir una persona cuando quieras. Nuestro equipo te responderá en horario de atención.',
      );

      // The assistant's line replaces the "no agents" warning
      store.selectTeam('t-reclamos');
      expect(store.areaNotice()).toBe(
        'Te responde Bruno (IA) al instante. Puedes pedir una persona cuando quieras.',
      );
    });
  });
});
