import { Injectable, signal } from '@angular/core';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';

export const PANEL_SOCKET_PATH = '/ws/panel';
const RECONNECT_DELAY_MS = 3000;
const HEARTBEAT_MS = 10000;

/** The panel socket on the host the page comes from: `wss:` under https, `ws:` otherwise. */
export function panelBrokerUrl(location: Pick<Location, 'protocol' | 'host'>): string {
  const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${scheme}//${location.host}${PANEL_SOCKET_PATH}`;
}

/**
 * STOMP client of the panel. It only subscribes: the server refuses frames sent by the client.
 *
 * Subscriptions are kept here, not in the client: every new session attaches them again, and the
 * reconnect listeners run after that, so a store can reload what it missed while the socket was down.
 */
@Injectable({ providedIn: 'root' })
export class RealtimeClient {
  readonly connected = signal(false);

  private client: Client | null = null;
  /** Whether the current client has been connected before, so the next connection is a reconnect. */
  private connectedBefore = false;
  private readonly listeners = new Map<string, Set<(payload: unknown) => void>>();
  private readonly attached = new Map<string, StompSubscription>();
  private readonly reconnectListeners = new Set<() => void>();

  connect(): void {
    if (this.client) {
      return;
    }
    const client: Client = new Client({
      brokerURL: panelBrokerUrl(location),
      reconnectDelay: RECONNECT_DELAY_MS,
      heartbeatIncoming: HEARTBEAT_MS,
      heartbeatOutgoing: HEARTBEAT_MS,
      onConnect: () => this.onOpen(client),
      onWebSocketClose: () => this.onClose(client),
    });
    this.client = client;
    this.connectedBefore = false;
    client.activate();
  }

  disconnect(): void {
    const client = this.client;
    this.client = null;
    this.attached.clear();
    this.connected.set(false);
    void client?.deactivate();
  }

  /** Receives the JSON body of every message on the destination. Returns the unsubscribe function. */
  subscribe<T>(destination: string, handler: (payload: T) => void): () => void {
    const listener = (payload: unknown): void => handler(payload as T);
    const set = this.listeners.get(destination) ?? new Set<(payload: unknown) => void>();
    set.add(listener);
    this.listeners.set(destination, set);

    if (this.connected() && this.client) {
      this.attach(this.client, destination);
    }
    return () => this.unsubscribe(destination, listener);
  }

  /** Runs after every reconnect (not after the first connection). Returns the removal function. */
  onReconnect(listener: () => void): () => void {
    this.reconnectListeners.add(listener);
    return () => {
      this.reconnectListeners.delete(listener);
    };
  }

  private onOpen(client: Client): void {
    if (client !== this.client) {
      return;
    }
    const reconnected = this.connectedBefore;
    this.connectedBefore = true;
    this.connected.set(true);
    for (const destination of this.listeners.keys()) {
      this.attach(client, destination);
    }
    if (reconnected) {
      for (const listener of this.reconnectListeners) {
        listener();
      }
    }
  }

  private onClose(client: Client): void {
    if (client !== this.client) {
      return;
    }
    this.attached.clear();
    this.connected.set(false);
  }

  private attach(client: Client, destination: string): void {
    if (this.attached.has(destination)) {
      return;
    }
    const subscription = client.subscribe(destination, (message: IMessage) =>
      this.dispatch(destination, message),
    );
    this.attached.set(destination, subscription);
  }

  private unsubscribe(destination: string, listener: (payload: unknown) => void): void {
    const set = this.listeners.get(destination);
    if (!set?.delete(listener) || set.size > 0) {
      return;
    }
    this.listeners.delete(destination);
    this.attached.get(destination)?.unsubscribe();
    this.attached.delete(destination);
  }

  private dispatch(destination: string, message: IMessage): void {
    let payload: unknown;
    try {
      payload = JSON.parse(message.body);
    } catch {
      return;
    }
    for (const listener of [...(this.listeners.get(destination) ?? [])]) {
      listener(payload);
    }
  }
}
