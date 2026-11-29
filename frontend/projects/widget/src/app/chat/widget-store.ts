import { DOCUMENT } from '@angular/common';
import { DestroyRef, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';
import {
  ConversationStatus,
  TeamAvailability,
  VisitorConversation,
  VisitorMessage,
  VisitorRealtimeEvent,
  WidgetChannel,
} from '../api/models';
import { WidgetApi } from '../api/widget-api';
import {
  lastAssistantName,
  lastMemberName,
  lastMemberMessage,
  lastMessageId,
  mergeMessages,
} from '../core/messages';
import { HostBridge } from '../core/host-bridge';
import { VisitorSession } from '../core/visitor-session';
import {
  MESSAGE_MAX_LENGTH,
  START_FIELDS,
  StartErrors,
  StartForm,
  emptyStartForm,
  toStartRequest,
  validateStart,
} from '../core/validation';
import { RealtimeService } from '../realtime/realtime.service';

export const UNAVAILABLE_MESSAGE = 'Este chat no está disponible.';
const LOAD_ERROR_MESSAGE = 'No pudimos cargar el chat. Recarga la página para intentarlo de nuevo.';
const START_ERROR_MESSAGE = 'No pudimos iniciar el chat. Inténtalo de nuevo.';
const SEND_ERROR_MESSAGE = 'No pudimos enviar tu mensaje. Inténtalo de nuevo.';
const RATE_LIMIT_MESSAGE = 'Hay demasiados intentos. Espera un momento y vuelve a intentarlo.';
const SESSION_EXPIRED_MESSAGE = 'Tu sesión de chat ya no es válida. Envía tu mensaje de nuevo.';
const PERSON_REQUEST_ERROR_MESSAGE = 'No pudimos avisar a una persona. Inténtalo de nuevo.';

/** While the panel is open and visible, the area statuses are read again this often. Closed, nothing is read. */
export const AVAILABILITY_REFRESH_MS = 20_000;
/** An opening right after a read (the boot) does not read again. */
const FRESH_CHANNEL_MS = 5_000;
/** The "escribiendo…" line goes away after this long without news from the assistant. */
export const ASSISTANT_TYPING_TIMEOUT_MS = 30_000;
/** After asking for a person the button stays off this long, or until the status changes. */
export const PERSON_REQUEST_WAIT_MS = 10_000;

/** Shown under the area when an assistant attends it. Replaces the availability notices. */
const ASSISTANT_CLOSED_NOTE = 'Nuestro equipo te responderá en horario de atención.';

const AREA_STATUS_LABELS: Record<TeamAvailability, string> = {
  AVAILABLE: 'En línea',
  NO_AGENTS: 'Sin ejecutivos conectados',
  CLOSED: 'Fuera de horario',
};

/** Shown under the area choice when the selected area cannot answer right away. Available areas show nothing. */
const AREA_NOTICES: Record<TeamAvailability, string | null> = {
  AVAILABLE: null,
  NO_AGENTS:
    'En este momento no hay ejecutivos conectados. Déjanos tu mensaje y te responderemos apenas podamos.',
  CLOSED: 'Fuera de horario: déjanos tu mensaje y te responderemos apenas volvamos.',
};

/** The waiting line of the chat, by the status of the area the conversation was started in. */
const WAITING_TEXTS: Record<TeamAvailability, string> = {
  AVAILABLE: 'Esperando a un ejecutivo…',
  NO_AGENTS: 'Te responderemos apenas un ejecutivo se conecte.',
  CLOSED: 'Fuera de horario. Te responderemos apenas volvamos.',
};

export interface AreaOption {
  id: string;
  name: string;
  status: TeamAvailability;
  statusLabel: string;
  /** Only AVAILABLE areas get the green dot. */
  online: boolean;
  /** The assistant's name while it attends this area; null otherwise. */
  assistantName: string | null;
}

/** The line for an area an assistant attends: it says so, and the availability notices give way to it. */
function assistantNotice(name: string, status: TeamAvailability): string {
  const line = `Te responde ${name} (IA) al instante. Puedes pedir una persona cuando quieras.`;
  return status === 'CLOSED' ? `${line} ${ASSISTANT_CLOSED_NOTE}` : line;
}

export type WidgetPhase = 'loading' | 'unavailable' | 'start' | 'chat';

/** The line under the store's name: online when some area answers now. */
export interface ChannelStatus {
  readonly tone: 'online' | 'away' | 'closed';
  readonly label: string;
}

/**
 * The widget state: boot, start screen, chat. Calls the REST API and keeps the real-time subscription for the open
 * conversation. A 401 forgets the visitor token and goes back to the start screen.
 */
@Injectable({ providedIn: 'root' })
export class WidgetStore {
  private readonly api = inject(WidgetApi);
  private readonly visitor = inject(VisitorSession);
  private readonly realtime = inject(RealtimeService);
  private readonly bridge = inject(HostBridge);
  private readonly document = inject(DOCUMENT);

  readonly phase = signal<WidgetPhase>('loading');
  readonly channel = signal<WidgetChannel | null>(null);
  readonly unavailableMessage = signal(UNAVAILABLE_MESSAGE);

  readonly startErrors = signal<StartErrors>({});
  readonly startNotice = signal<string | null>(null);
  readonly starting = signal(false);
  /** The area the visitor picked on the start screen; with one area it is that area. Empty when nothing is picked. */
  readonly selectedTeamId = signal('');

  readonly conversation = signal<VisitorConversation | null>(null);
  readonly messages = signal<readonly VisitorMessage[]>([]);
  readonly sending = signal(false);
  readonly sendError = signal<string | null>(null);
  /** True right after a new conversation was started, so the chat can move the focus to the composer. */
  readonly openedFromStart = signal(false);
  /** Member messages that arrived while the panel was closed. Reset when the panel opens. */
  readonly unseenCount = signal(0);
  /** The assistant is writing a reply. Cleared by any message, by a status change away from AI, or by a timeout. */
  readonly assistantTyping = signal(false);
  /** A request for a person is on its way to the server. */
  readonly requestingPerson = signal(false);
  /** The request was accepted: the button stays off until the status changes or PERSON_REQUEST_WAIT_MS pass. */
  readonly personRequested = signal(false);
  readonly personRequestError = signal<string | null>(null);

  readonly status = computed<ConversationStatus | null>(() => this.conversation()?.status ?? null);
  readonly isAiAttending = computed(() => this.status() === 'AI');
  readonly assigneeName = computed(() => lastMemberName(this.messages()));
  /** The name on the assistant's newest message; the chat falls back to a generic name before its first reply. */
  readonly assistantName = computed(() => lastAssistantName(this.messages()));

  readonly areas = computed<AreaOption[]>(() =>
    (this.channel()?.teams ?? []).map((team) => ({
      id: team.id,
      name: team.name,
      status: team.status,
      statusLabel: AREA_STATUS_LABELS[team.status],
      online: team.status === 'AVAILABLE',
      assistantName: team.assistantName ?? null,
    })),
  );
  readonly channelStatus = computed<ChannelStatus | null>(() => {
    const areas = this.areas();
    if (areas.length === 0) {
      return null;
    }
    // The assistant answers at once, whatever the people's availability
    if (this.isAiAttending()) {
      return { tone: 'online', label: `Te atiende ${this.assistantName() ?? 'relAI'} (IA)` };
    }
    if (areas.some((area) => area.status === 'AVAILABLE')) {
      return { tone: 'online', label: 'En línea' };
    }
    return areas.every((area) => area.status === 'CLOSED')
      ? { tone: 'closed', label: 'Fuera de horario' }
      : { tone: 'away', label: 'Te responderemos apenas podamos' };
  });
  /** With a single area the choice is skipped and its status is shown on its own. */
  readonly soleArea = computed<AreaOption | null>(() => {
    const areas = this.areas();
    return areas.length === 1 ? areas[0] : null;
  });
  readonly selectedArea = computed<AreaOption | null>(
    () => this.areas().find((area) => area.id === this.selectedTeamId()) ?? this.soleArea(),
  );
  /**
   * The notice for the selected (or only) area. An assistant that attends the area says so instead of the
   * availability notice; otherwise null when the area is available or nothing is selected.
   */
  readonly areaNotice = computed<string | null>(() => {
    const area = this.selectedArea();
    if (area === null) {
      return null;
    }
    if (area.assistantName !== null) {
      return assistantNotice(area.assistantName, area.status);
    }
    return AREA_NOTICES[area.status] ?? null;
  });

  /** The current status of the area the open conversation was started in. */
  readonly conversationArea = computed<TeamAvailability | null>(() => {
    const conversation = this.conversation();
    if (conversation === null) {
      return null;
    }
    return this.channel()?.teams.find((team) => team.id === conversation.teamId)?.status ?? null;
  });
  /** The waiting line: the softer texts for an area that is not available. Unknown areas keep the usual text. */
  readonly waitingText = computed<string>(() => {
    const availability = this.conversationArea() ?? 'AVAILABLE';
    return WAITING_TEXTS[availability] ?? WAITING_TEXTS.AVAILABLE;
  });

  private publicKey: string | null = null;
  private lastReadSent: string | null = null;
  /** When the channel was last read (ms since epoch); 0 before the first read. */
  private channelReadAt = 0;
  private refreshTimer: ReturnType<typeof setInterval> | null = null;
  private typingTimer: ReturnType<typeof setTimeout> | null = null;
  private personTimer: ReturnType<typeof setTimeout> | null = null;
  private readonly visible = signal(this.document.visibilityState === 'visible');
  /** The panel is in use: open, on screen, and showing the start screen or a chat. */
  private readonly active = computed(
    () =>
      this.bridge.open() && this.visible() && (this.phase() === 'start' || this.phase() === 'chat'),
  );

  constructor() {
    // The loader opens and closes the panel outside the store. Each opening clears the count and marks the newest
    // member message read; the effect also runs once at start, when the panel is already open.
    effect(() => {
      if (this.bridge.open()) {
        untracked(() => this.onPanelOpened());
      }
    });
    // Lazy while closed, live while open: the area statuses (an agent connects, the hours end) are read again on
    // every opening and then every AVAILABILITY_REFRESH_MS, until the panel closes or the tab is hidden.
    effect(() => {
      if (this.active()) {
        untracked(() => this.startRefreshing());
      } else {
        this.stopRefreshing();
      }
    });
    inject(DestroyRef).onDestroy(() => {
      this.stopRefreshing();
      this.resetAssistant();
    });
  }

  /** The tab was shown or hidden: refresh while it shows, and mark read what the visitor now sees. */
  onVisibilityChange(): void {
    this.visible.set(this.document.visibilityState === 'visible');
    this.markReadIfVisible();
  }

  /** Reads the channel, then shows the open (or last closed) conversation of this visitor, or the start screen. */
  async boot(publicKey: string | null): Promise<void> {
    if (publicKey === null) {
      this.showUnavailable(UNAVAILABLE_MESSAGE);
      return;
    }
    this.publicKey = publicKey;
    this.visitor.open(publicKey);
    try {
      const channel = await firstValueFrom(this.api.channel(publicKey));
      this.channelReadAt = Date.now();
      this.channel.set(channel);
      this.selectedTeamId.set(emptyStartForm(channel).teamId);
    } catch (error) {
      this.showUnavailable(statusOf(error) === 404 ? UNAVAILABLE_MESSAGE : LOAD_ERROR_MESSAGE);
      return;
    }
    if (this.visitor.token() === null) {
      this.showStart();
      return;
    }
    await this.resume();
  }

  selectTeam(teamId: string): void {
    this.selectedTeamId.set(teamId);
  }

  /** Sends the form. The area status never blocks it: an area that is not available still takes the message. */
  async start(form: StartForm): Promise<void> {
    const channel = this.channel();
    if (channel === null || this.publicKey === null || this.starting()) {
      return;
    }
    const errors = validateStart(form, channel);
    this.startErrors.set(errors);
    this.startNotice.set(null);
    if (Object.keys(errors).length > 0) {
      return;
    }

    this.starting.set(true);
    try {
      const started = await firstValueFrom(
        this.api.start(toStartRequest(form, channel, this.publicKey)),
      );
      if (started.token !== null) {
        this.visitor.save(started.token);
      }
      this.openChat(started.conversation, started.messages, true);
    } catch (error) {
      this.startFailed(error);
    } finally {
      this.starting.set(false);
    }
  }

  /** Leaves the closed conversation on screen and goes to the start screen; the visitor token stays. */
  startNewConversation(): void {
    this.realtime.disconnect();
    this.conversation.set(null);
    this.messages.set([]);
    this.sendError.set(null);
    this.resetAssistant();
    this.setUnseen(0);
    this.showStart();
  }

  /** Posts a message. Writing in a closed conversation reopens it on the server. */
  async send(text: string): Promise<boolean> {
    const conversation = this.conversation();
    if (conversation === null || this.sending()) {
      return false;
    }
    const body = text.trim();
    if (body === '') {
      this.sendError.set('Escribe un mensaje.');
      return false;
    }
    if (body.length > MESSAGE_MAX_LENGTH) {
      this.sendError.set(`Usa como máximo ${MESSAGE_MAX_LENGTH} caracteres.`);
      return false;
    }

    this.sending.set(true);
    this.sendError.set(null);
    try {
      const message = await firstValueFrom(this.api.postMessage(conversation.id, body));
      if (this.conversation()?.id === conversation.id) {
        this.addMessages([message]);
        if (conversation.status === 'CLOSED') {
          this.setStatus('WAITING');
          this.connectRealtime();
        }
      }
      return true;
    } catch (error) {
      this.sendFailed(error);
      return false;
    } finally {
      this.sending.set(false);
    }
  }

  /**
   * Asks for a person while the assistant attends. Nothing changes on screen until the server's status event says
   * so; the button stays off meanwhile. Ignored when the conversation is not with the assistant.
   */
  async requestPerson(): Promise<void> {
    const conversation = this.conversation();
    if (
      conversation === null ||
      conversation.status !== 'AI' ||
      this.requestingPerson() ||
      this.personRequested()
    ) {
      return;
    }

    this.requestingPerson.set(true);
    this.personRequestError.set(null);
    try {
      await firstValueFrom(this.api.requestPerson(conversation.id));
      // A status event may have arrived first: then there is nothing left to wait for
      if (this.conversation()?.id === conversation.id && this.status() === 'AI') {
        this.awaitPerson();
      }
    } catch (error) {
      if (statusOf(error) === 401) {
        this.forgetSession();
        return;
      }
      this.personRequestError.set(PERSON_REQUEST_ERROR_MESSAGE);
    } finally {
      this.requestingPerson.set(false);
    }
  }

  /** Marks the newest member message as read while the panel is open and the document visible. Best effort. */
  markReadIfVisible(): void {
    const conversation = this.conversation();
    if (
      !this.bridge.open() ||
      this.phase() !== 'chat' ||
      conversation === null ||
      document.visibilityState !== 'visible'
    ) {
      return;
    }
    const member = lastMemberMessage(this.messages());
    if (member === null || member.id === this.lastReadSent) {
      return;
    }
    this.lastReadSent = member.id;
    this.api.markRead(conversation.id, member.id).subscribe({
      error: (error: unknown) => {
        if (statusOf(error) === 401) {
          this.forgetSession();
        }
      },
    });
  }

  /** Reads the channel again for the current area statuses. Best effort: a failed read keeps what is on screen. */
  async refreshChannel(): Promise<void> {
    const publicKey = this.publicKey;
    if (publicKey === null) {
      return;
    }
    this.channelReadAt = Date.now();
    try {
      const channel = await firstValueFrom(this.api.channel(publicKey));
      this.channel.set(channel);
      // An area that left the channel cannot stay picked
      if (!channel.teams.some((team) => team.id === this.selectedTeamId())) {
        this.selectedTeamId.set(emptyStartForm(channel).teamId);
      }
    } catch (error) {
      // The channel was paused or removed: a visitor who has not written yet cannot start
      if (statusOf(error) === 404 && this.phase() === 'start') {
        this.showUnavailable(UNAVAILABLE_MESSAGE);
      }
    }
  }

  private startRefreshing(): void {
    if (this.refreshTimer !== null) {
      return;
    }
    if (Date.now() - this.channelReadAt > FRESH_CHANNEL_MS) {
      void this.refreshChannel();
    }
    this.refreshTimer = setInterval(() => void this.refreshChannel(), AVAILABILITY_REFRESH_MS);
  }

  private stopRefreshing(): void {
    if (this.refreshTimer !== null) {
      clearInterval(this.refreshTimer);
      this.refreshTimer = null;
    }
  }

  private async resume(): Promise<void> {
    let conversations: VisitorConversation[];
    try {
      conversations = await firstValueFrom(this.api.conversations());
    } catch (error) {
      if (statusOf(error) === 401) {
        this.forgetSession();
      } else {
        this.showUnavailable(LOAD_ERROR_MESSAGE);
      }
      return;
    }
    // The list is newest first: the newest open conversation wins, else the newest closed one.
    const current =
      conversations.find((conversation) => conversation.status !== 'CLOSED') ??
      conversations.find((conversation) => conversation.status === 'CLOSED');
    if (current === undefined) {
      this.showStart();
      return;
    }
    await this.loadChat(current);
  }

  private async loadChat(conversation: VisitorConversation): Promise<void> {
    let messages: VisitorMessage[];
    try {
      messages = await firstValueFrom(this.api.messages(conversation.id));
    } catch (error) {
      const status = statusOf(error);
      if (status === 401) {
        this.forgetSession();
      } else if (status === 404) {
        this.showStart();
      } else {
        this.showUnavailable(LOAD_ERROR_MESSAGE);
      }
      return;
    }
    this.openChat(conversation, messages, false);
  }

  private openChat(
    conversation: VisitorConversation,
    messages: readonly VisitorMessage[],
    fromStart: boolean,
  ): void {
    this.conversation.set(conversation);
    this.messages.set(mergeMessages([], messages));
    this.openedFromStart.set(fromStart);
    this.lastReadSent = null;
    this.sendError.set(null);
    this.resetAssistant();
    // The server says what is still unread from earlier visits; later messages add to it while the chat is closed.
    this.setUnseen(fromStart || this.bridge.open() ? 0 : conversation.unread);
    this.phase.set('chat');
    this.connectRealtime();
    this.markReadIfVisible();
  }

  private connectRealtime(): void {
    const conversation = this.conversation();
    const token = this.visitor.token();
    if (conversation === null || token === null || conversation.status === 'CLOSED') {
      this.realtime.disconnect();
      return;
    }
    let connects = 0;
    this.realtime.connect({
      conversationId: conversation.id,
      token,
      onConnect: () => {
        connects += 1;
        void this.catchUp(conversation.id);
        // A reconnect may have missed a status event (taken, closed): read the status again
        if (connects > 1) {
          void this.refreshStatus(conversation.id);
        }
      },
      onEvent: (event) => this.applyEvent(conversation.id, event),
      onUnauthorized: () => this.forgetSession(),
    });
  }

  private async catchUp(conversationId: string): Promise<void> {
    const after = lastMessageId(this.messages()) ?? undefined;
    try {
      const missed = await firstValueFrom(this.api.messages(conversationId, after));
      if (this.conversation()?.id === conversationId) {
        this.addMessages(missed);
      }
    } catch (error) {
      if (statusOf(error) === 401) {
        this.forgetSession();
      }
    }
  }

  private async refreshStatus(conversationId: string): Promise<void> {
    try {
      const conversations = await firstValueFrom(this.api.conversations());
      const current = conversations.find((conversation) => conversation.id === conversationId);
      if (current !== undefined && this.conversation()?.id === conversationId) {
        this.setStatus(current.status);
      }
    } catch (error) {
      if (statusOf(error) === 401) {
        this.forgetSession();
      }
    }
  }

  private applyEvent(conversationId: string, event: VisitorRealtimeEvent): void {
    if (this.conversation()?.id !== conversationId) {
      return;
    }
    if (event.type === 'typing') {
      if (event.status === 'AI') {
        this.showTyping();
      }
      return;
    }
    if (event.type === 'message') {
      this.hideTyping();
    }
    if (
      event.type === 'message' &&
      event.message !== null &&
      event.message.conversationId === conversationId
    ) {
      this.addMessages([event.message]);
    }
    if (event.type === 'conversation') {
      this.setStatus(event.status);
    }
  }

  private setStatus(status: ConversationStatus): void {
    this.conversation.update((conversation) =>
      conversation === null ? null : { ...conversation, status },
    );
    if (status !== 'AI') {
      this.hideTyping();
      this.clearPersonWait();
    }
    if (status === 'CLOSED') {
      this.realtime.disconnect();
    }
  }

  private addMessages(incoming: readonly VisitorMessage[]): void {
    const known = new Set(this.messages().map((message) => message.id));
    const merged = mergeMessages(this.messages(), incoming);
    this.messages.set(merged);
    const fresh = merged.filter(
      (message) =>
        (message.senderType === 'MEMBER' || message.senderType === 'AI') && !known.has(message.id),
    ).length;
    if (fresh > 0 && !this.bridge.open()) {
      this.setUnseen(this.unseenCount() + fresh);
    }
    this.markReadIfVisible();
  }

  private onPanelOpened(): void {
    this.setUnseen(0);
    this.markReadIfVisible();
  }

  /** Sets the unseen count and tells the loader, only when the number changes. */
  private setUnseen(count: number): void {
    if (count === this.unseenCount()) {
      return;
    }
    this.unseenCount.set(count);
    this.bridge.unread(count);
  }

  private startFailed(error: unknown): void {
    switch (statusOf(error)) {
      case 400: {
        const fieldErrors = fieldErrorsOf(error, START_FIELDS);
        this.startErrors.set(fieldErrors);
        const detail = problemOf(error).detail;
        this.startNotice.set(
          Object.keys(fieldErrors).length > 0 ? null : (detail ?? START_ERROR_MESSAGE),
        );
        return;
      }
      case 401:
        this.visitor.forget();
        this.startNotice.set(SESSION_EXPIRED_MESSAGE);
        return;
      case 429:
        this.startNotice.set(RATE_LIMIT_MESSAGE);
        return;
      default:
        this.startNotice.set(START_ERROR_MESSAGE);
    }
  }

  private sendFailed(error: unknown): void {
    const status = statusOf(error);
    if (status === 401) {
      this.forgetSession();
      return;
    }
    const serverMessage = status === 400 ? problemOf(error).errors?.['message'] : undefined;
    this.sendError.set(serverMessage ?? SEND_ERROR_MESSAGE);
  }

  /** The token is no longer valid: forget it, drop the chat and go to the start screen. */
  private forgetSession(): void {
    this.realtime.disconnect();
    this.visitor.forget();
    this.conversation.set(null);
    this.messages.set([]);
    this.resetAssistant();
    this.setUnseen(0);
    this.showStart();
  }

  /** Forgets the assistant state of the open conversation: the typing line and the wait for a person. */
  private resetAssistant(): void {
    this.hideTyping();
    this.clearPersonWait();
    this.personRequestError.set(null);
  }

  /** Shows the typing line and restarts its timeout: every typing event is news. */
  private showTyping(): void {
    this.clearTypingTimer();
    this.assistantTyping.set(true);
    this.typingTimer = setTimeout(() => {
      this.typingTimer = null;
      this.assistantTyping.set(false);
    }, ASSISTANT_TYPING_TIMEOUT_MS);
  }

  private hideTyping(): void {
    this.clearTypingTimer();
    this.assistantTyping.set(false);
  }

  private clearTypingTimer(): void {
    if (this.typingTimer !== null) {
      clearTimeout(this.typingTimer);
      this.typingTimer = null;
    }
  }

  private awaitPerson(): void {
    this.clearPersonTimer();
    this.personRequested.set(true);
    this.personTimer = setTimeout(() => {
      this.personTimer = null;
      this.personRequested.set(false);
    }, PERSON_REQUEST_WAIT_MS);
  }

  private clearPersonWait(): void {
    this.clearPersonTimer();
    this.personRequested.set(false);
  }

  private clearPersonTimer(): void {
    if (this.personTimer !== null) {
      clearTimeout(this.personTimer);
      this.personTimer = null;
    }
  }

  private showStart(): void {
    this.startErrors.set({});
    this.phase.set('start');
  }

  private showUnavailable(message: string): void {
    this.unavailableMessage.set(message);
    this.phase.set('unavailable');
  }
}
