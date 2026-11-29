import { Injectable } from '@angular/core';
import { Client } from '@stomp/stompjs';
import { VisitorRealtimeEvent } from '../api/models';

export interface RealtimeHandlers {
  readonly conversationId: string;
  readonly token: string;
  /** Runs on every (re)connect, so the store can catch up on the messages missed meanwhile. */
  onConnect(): void;
  onEvent(event: VisitorRealtimeEvent): void;
  /** The server refused the visitor token (a STOMP ERROR frame). */
  onUnauthorized(): void;
}

/** Real time for the open conversation. The widget only subscribes; it never sends STOMP frames. */
export abstract class RealtimeService {
  abstract connect(handlers: RealtimeHandlers): void;
  abstract disconnect(): void;
}

const RECONNECT_DELAY_MS = 3000;
const HEARTBEAT_MS = 10000;

export function widgetSocketUrl(location: Pick<Location, 'protocol' | 'host'>): string {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
  return `${scheme}://${location.host}/ws/widget`;
}

function parseEvent(body: string): VisitorRealtimeEvent | null {
  try {
    const parsed: unknown = JSON.parse(body);
    return typeof parsed === 'object' && parsed !== null && 'type' in parsed
      ? (parsed as VisitorRealtimeEvent)
      : null;
  } catch {
    return null;
  }
}

@Injectable()
export class StompRealtimeService extends RealtimeService {
  private client: Client | null = null;

  connect(handlers: RealtimeHandlers): void {
    this.disconnect();
    const client: Client = new Client({
      brokerURL: widgetSocketUrl(window.location),
      connectHeaders: { token: handlers.token },
      reconnectDelay: RECONNECT_DELAY_MS,
      heartbeatIncoming: HEARTBEAT_MS,
      heartbeatOutgoing: HEARTBEAT_MS,
      onConnect: () => {
        if (this.client !== client) {
          return;
        }
        client.subscribe(`/topic/visitor.conversation.${handlers.conversationId}`, (frame) => {
          const event = parseEvent(frame.body);
          if (event !== null) {
            handlers.onEvent(event);
          }
        });
        handlers.onConnect();
      },
      onStompError: () => {
        if (this.client !== client) {
          return;
        }
        this.disconnect();
        handlers.onUnauthorized();
      },
    });
    this.client = client;
    client.activate();
  }

  disconnect(): void {
    const client = this.client;
    this.client = null;
    void client?.deactivate();
  }
}
