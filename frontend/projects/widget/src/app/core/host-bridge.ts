import { DestroyRef, Injectable, InjectionToken, Signal, inject, signal } from '@angular/core';

/** The parts of the window the bridge reads. The app provides the real window; the tests provide a fake one. */
export interface HostWindow {
  readonly self: Window;
  readonly parent: Window;
  readonly location: { readonly ancestorOrigins?: ArrayLike<string> | null };
  readonly document: { readonly referrer: string };
  addEventListener(type: 'message', listener: (event: MessageEvent) => void): void;
  removeEventListener(type: 'message', listener: (event: MessageEvent) => void): void;
}

export const HOST_WINDOW = new InjectionToken<HostWindow>('HOST_WINDOW', {
  providedIn: 'root',
  factory: () => window,
});

/** Messages the widget posts to the loader on the store's page. */
export type HostMessage =
  { type: 'relay:ready' } | { type: 'relay:unread'; count: number } | { type: 'relay:close' };

/**
 * The link with the loader on the store's page. Embedded (inside the loader's iframe) it reports the state and
 * follows the panel visibility; opened directly, as in development, it is always open and posts nothing.
 */
@Injectable({ providedIn: 'root' })
export class HostBridge {
  private readonly host = inject(HOST_WINDOW);

  /** True when the widget runs inside a page that embeds it. */
  readonly embedded: boolean = this.host.parent !== this.host.self;
  /** The embedding page's origin, the only target origin for posts. Null when it is unknown: nothing is posted. */
  private readonly parentOrigin: string | null = this.embedded ? parentOriginOf(this.host) : null;
  private readonly isOpen = signal(!this.embedded);

  /** True while the panel is visible. Embedded, it starts closed until the loader says otherwise. */
  readonly open: Signal<boolean> = this.isOpen.asReadonly();

  constructor() {
    if (this.embedded) {
      const listener = (event: MessageEvent): void => this.onMessage(event);
      this.host.addEventListener('message', listener);
      inject(DestroyRef).onDestroy(() => this.host.removeEventListener('message', listener));
    }
  }

  ready(): void {
    this.post({ type: 'relay:ready' });
  }

  unread(count: number): void {
    this.post({ type: 'relay:unread', count });
  }

  close(): void {
    this.post({ type: 'relay:close' });
  }

  private onMessage(event: MessageEvent): void {
    if (event.source !== this.host.parent) {
      return;
    }
    if (this.parentOrigin !== null && event.origin !== this.parentOrigin) {
      return;
    }
    // The loader sends relay:open and relay:hidden; anything else is ignored.
    switch (typeOf(event.data)) {
      case 'relay:open':
        this.isOpen.set(true);
        break;
      case 'relay:hidden':
        this.isOpen.set(false);
        break;
    }
  }

  private post(message: HostMessage): void {
    if (this.parentOrigin === null) {
      return;
    }
    this.host.parent.postMessage(message, this.parentOrigin);
  }
}

function typeOf(data: unknown): string | null {
  if (typeof data !== 'object' || data === null) {
    return null;
  }
  const type = (data as { type?: unknown }).type;
  return typeof type === 'string' ? type : null;
}

/** The origin of a URL, or null when it is missing, opaque or malformed. */
function originOf(url: string | null | undefined): string | null {
  if (!url || url === 'null') {
    return null;
  }
  try {
    const origin = new URL(url).origin;
    return origin === 'null' ? null : origin;
  } catch {
    return null;
  }
}

/** The ancestor origin when the browser gives it (Chromium, WebKit), else the referrer (the loader sends its origin). */
function parentOriginOf(host: HostWindow): string | null {
  return originOf(host.location.ancestorOrigins?.[0]) ?? originOf(host.document.referrer);
}
