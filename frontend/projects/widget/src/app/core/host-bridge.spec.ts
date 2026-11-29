import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { HOST_WINDOW, HostBridge, HostWindow } from './host-bridge';

const PARENT_ORIGIN = 'https://tienda.example';

interface FakeHostOptions {
  /** Defaults to embedded. */
  embedded?: boolean;
  ancestorOrigins?: string[] | undefined;
  referrer?: string;
}

/** A window whose parent is a fake; `deliver` plays a message from a source, by default the parent. */
function fakeHost(options: FakeHostOptions = {}) {
  const self = {} as Window;
  const postMessage = vi.fn();
  const parent = (options.embedded === false ? self : { postMessage }) as unknown as Window;
  let listener: ((event: MessageEvent) => void) | null = null;
  const win = {
    self,
    parent,
    location: { ancestorOrigins: options.ancestorOrigins },
    document: { referrer: options.referrer ?? '' },
    addEventListener: vi.fn((_type: 'message', fn: (event: MessageEvent) => void) => {
      listener = fn;
    }),
    removeEventListener: vi.fn(),
  } as unknown as HostWindow;

  return {
    win,
    parent,
    postMessage,
    addEventListener: win.addEventListener,
    deliver(data: unknown, from: { source?: unknown; origin?: string } = {}): void {
      listener?.({
        source: 'source' in from ? from.source : parent,
        origin: from.origin ?? PARENT_ORIGIN,
        data,
      } as unknown as MessageEvent);
    },
  };
}

function bridgeFor(host: ReturnType<typeof fakeHost>): HostBridge {
  TestBed.configureTestingModule({ providers: [{ provide: HOST_WINDOW, useValue: host.win }] });
  return TestBed.inject(HostBridge);
}

describe('HostBridge', () => {
  it('is open and posts nothing when the widget is not embedded', () => {
    const host = fakeHost({ embedded: false, ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    expect(bridge.embedded).toBe(false);
    expect(bridge.open()).toBe(true);
    expect(host.addEventListener).not.toHaveBeenCalled();

    bridge.ready();
    bridge.unread(3);
    bridge.close();
    expect(host.postMessage).not.toHaveBeenCalled();
  });

  it('starts closed when embedded and follows relay:open and relay:hidden from the parent', () => {
    const host = fakeHost({ ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    expect(bridge.embedded).toBe(true);
    expect(bridge.open()).toBe(false);

    host.deliver({ type: 'relay:open' });
    expect(bridge.open()).toBe(true);

    host.deliver({ type: 'relay:hidden' });
    expect(bridge.open()).toBe(false);
  });

  it('ignores messages that do not come from the parent window', () => {
    const host = fakeHost({ ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    host.deliver({ type: 'relay:open' }, { source: {} });

    expect(bridge.open()).toBe(false);
  });

  it('ignores messages from another origin when the parent origin is known', () => {
    const host = fakeHost({ ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    host.deliver({ type: 'relay:open' }, { origin: 'https://evil.example' });

    expect(bridge.open()).toBe(false);
  });

  it('ignores messages that are not one of the two types, and malformed data', () => {
    const host = fakeHost({ ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    host.deliver(null);
    host.deliver('relay:open');
    host.deliver({ type: 42 });
    host.deliver({ type: 'relay:close' });
    host.deliver({ kind: 'relay:open' });
    expect(bridge.open()).toBe(false);

    host.deliver({ type: 'relay:open' });
    host.deliver({ type: 'relay:unknown' });
    expect(bridge.open()).toBe(true);
  });

  it('posts only to the parent origin, never to "*"', () => {
    const host = fakeHost({ ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    bridge.ready();
    bridge.unread(2);
    bridge.close();

    expect(host.postMessage.mock.calls).toEqual([
      [{ type: 'relay:ready' }, PARENT_ORIGIN],
      [{ type: 'relay:unread', count: 2 }, PARENT_ORIGIN],
      [{ type: 'relay:close' }, PARENT_ORIGIN],
    ]);
  });

  it('close() posts relay:close', () => {
    const host = fakeHost({ ancestorOrigins: [PARENT_ORIGIN] });
    const bridge = bridgeFor(host);

    bridge.close();

    expect(host.postMessage).toHaveBeenCalledWith({ type: 'relay:close' }, PARENT_ORIGIN);
  });

  it('takes the origin from the referrer when the browser has no ancestor origins', () => {
    const host = fakeHost({ referrer: 'https://tienda.example/productos?orden=precio' });
    const bridge = bridgeFor(host);

    bridge.ready();
    host.deliver({ type: 'relay:open' });

    expect(host.postMessage).toHaveBeenCalledWith({ type: 'relay:ready' }, PARENT_ORIGIN);
    expect(bridge.open()).toBe(true);
  });

  it('prefers the ancestor origin over the referrer', () => {
    const host = fakeHost({
      ancestorOrigins: [PARENT_ORIGIN],
      referrer: 'https://otra.example/',
    });
    const bridge = bridgeFor(host);

    bridge.close();

    expect(host.postMessage).toHaveBeenCalledWith({ type: 'relay:close' }, PARENT_ORIGIN);
  });

  it('posts nothing when the parent origin is unknown, and never falls back to "*"', () => {
    const host = fakeHost({ ancestorOrigins: undefined, referrer: '' });
    const bridge = bridgeFor(host);

    bridge.ready();
    bridge.unread(1);
    bridge.close();

    expect(host.postMessage).not.toHaveBeenCalled();
  });

  it('treats a malformed referrer as an unknown parent origin', () => {
    const host = fakeHost({ ancestorOrigins: undefined, referrer: 'no es una url' });
    const bridge = bridgeFor(host);

    bridge.close();

    expect(host.postMessage).not.toHaveBeenCalled();
  });
});
