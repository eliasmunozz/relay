import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { panelBrokerUrl, RealtimeClient } from './realtime';

interface FakeSubscription {
  readonly destination: string;
  readonly callback: (frame: { body: string }) => void;
  readonly unsubscribe: ReturnType<typeof vi.fn>;
}

interface FakeClientConfig {
  readonly brokerURL: string;
  readonly reconnectDelay: number;
  readonly heartbeatIncoming: number;
  readonly heartbeatOutgoing: number;
  readonly onConnect: () => void;
  readonly onWebSocketClose: () => void;
}

interface FakeClient {
  readonly config: FakeClientConfig;
  readonly activate: ReturnType<typeof vi.fn>;
  readonly deactivate: ReturnType<typeof vi.fn>;
  readonly subscribe: ReturnType<typeof vi.fn>;
  readonly subscriptions: FakeSubscription[];
}

const stomp = vi.hoisted(() => ({ clients: [] as unknown[] }));

vi.mock('@stomp/stompjs', () => {
  class Client {
    readonly activate = vi.fn();
    readonly deactivate = vi.fn(() => Promise.resolve());
    readonly subscriptions: {
      destination: string;
      callback: (frame: { body: string }) => void;
      unsubscribe: ReturnType<typeof vi.fn>;
    }[] = [];
    readonly subscribe = vi.fn(
      (destination: string, callback: (frame: { body: string }) => void) => {
        const unsubscribe = vi.fn();
        this.subscriptions.push({ destination, callback, unsubscribe });
        return { unsubscribe };
      },
    );

    constructor(readonly config: unknown) {
      stomp.clients.push(this);
    }
  }
  return { Client };
});

function lastClient(): FakeClient {
  const client = stomp.clients[stomp.clients.length - 1];
  if (!client) {
    throw new Error('No client was created');
  }
  return client as FakeClient;
}

describe('panelBrokerUrl', () => {
  it('uses wss under https and ws otherwise, on the same host', () => {
    expect(panelBrokerUrl({ protocol: 'https:', host: 'app.relay.test' })).toBe(
      'wss://app.relay.test/ws/panel',
    );
    expect(panelBrokerUrl({ protocol: 'http:', host: 'localhost:4200' })).toBe(
      'ws://localhost:4200/ws/panel',
    );
  });
});

describe('RealtimeClient', () => {
  let realtime: RealtimeClient;

  beforeEach(() => {
    stomp.clients.length = 0;
    realtime = new RealtimeClient();
  });

  afterEach(() => {
    realtime.disconnect();
  });

  it('connects with the panel socket and the agreed timings', () => {
    realtime.connect();

    const config = lastClient().config;
    expect(config.brokerURL).toBe(panelBrokerUrl(location));
    expect(config.reconnectDelay).toBe(3000);
    expect(config.heartbeatIncoming).toBe(10000);
    expect(config.heartbeatOutgoing).toBe(10000);
    expect(lastClient().activate).toHaveBeenCalled();
  });

  it('subscribes the destinations once connected and delivers the JSON body', () => {
    const handler = vi.fn();
    realtime.subscribe('/topic/inbox.t-ventas.site-norte', handler);
    realtime.connect();
    const client = lastClient();

    client.config.onConnect();

    expect(client.subscribe).toHaveBeenCalledWith(
      '/topic/inbox.t-ventas.site-norte',
      expect.any(Function),
    );
    expect(realtime.connected()).toBe(true);
    client.subscriptions[0]?.callback({ body: '{"type":"message","message":null}' });
    expect(handler).toHaveBeenCalledWith({ type: 'message', message: null });
  });

  it('attaches the subscriptions again after a reconnect and runs the reconnect listeners only then', () => {
    const listener = vi.fn();
    realtime.subscribe('/topic/conversation.conv-1', () => undefined);
    realtime.onReconnect(listener);
    realtime.connect();
    const client = lastClient();

    client.config.onConnect();
    expect(listener).not.toHaveBeenCalled();

    client.config.onWebSocketClose();
    expect(realtime.connected()).toBe(false);

    client.config.onConnect();
    expect(client.subscribe).toHaveBeenCalledTimes(2);
    expect(listener).toHaveBeenCalledTimes(1);
  });

  it('drops the server subscription only when its last handler leaves', () => {
    realtime.connect();
    const client = lastClient();
    client.config.onConnect();

    const first = realtime.subscribe('/topic/conversation.conv-1', () => undefined);
    const second = realtime.subscribe('/topic/conversation.conv-1', () => undefined);
    expect(client.subscribe).toHaveBeenCalledTimes(1);

    first();
    expect(client.subscriptions[0]?.unsubscribe).not.toHaveBeenCalled();

    second();
    expect(client.subscriptions[0]?.unsubscribe).toHaveBeenCalled();
  });

  it('deactivates the client on disconnect', () => {
    realtime.connect();
    const client = lastClient();
    client.config.onConnect();

    realtime.disconnect();

    expect(client.deactivate).toHaveBeenCalled();
    expect(realtime.connected()).toBe(false);
  });
});
