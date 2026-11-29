/*
 * Relay loader: runs on the store's page. Draws the chat button, opens and closes the widget iframe, and shows the
 * unread count. No framework, no dependencies, no globals besides window.Relay.
 *
 *   <script src="https://widget.<domain>/widget.js" data-channel="pk_..." async></script>
 *
 * Talks to the iframe with postMessage, checking both the origin and the source window on every message.
 */
(() => {
  interface RelayApi {
    open(): void;
    close(): void;
  }
  const w = window as Window & { Relay?: RelayApi };
  if (w.Relay) {
    return; // pasted twice
  }

  const script = document.currentScript as HTMLScriptElement | null;
  const publicKey = script?.dataset['channel'] ?? '';
  if (!script || !/^pk_[A-Za-z0-9_-]{20,64}$/.test(publicKey)) {
    console.warn('Relay: falta data-channel con la clave del chat.');
    return;
  }
  const widgetOrigin = new URL(script.src).origin;
  const frameUrl = `${widgetOrigin}/c/${encodeURIComponent(publicKey)}`;

  const host = document.createElement('div');
  host.setAttribute('data-relay', '');
  // Closed shadow root: the store's CSS cannot restyle the button, and its scripts cannot reach inside easily
  const root = host.attachShadow({ mode: 'closed' });
  root.innerHTML = `
    <style>
      :host { all: initial; }
      .launcher {
        position: fixed; right: 20px; bottom: 20px; z-index: 2147483000;
        width: 56px; height: 56px; border: 0; border-radius: 50%; cursor: pointer;
        background: #18181b; color: #fff;
        box-shadow: 0 1px 2px rgba(0,0,0,.12), 0 8px 24px rgba(0,0,0,.18);
        display: flex; align-items: center; justify-content: center;
        transition: transform 160ms cubic-bezier(.2,0,0,1), background-color 160ms;
      }
      .launcher:hover { background: #3f3f46; transform: scale(1.05); }
      .launcher:focus-visible { outline: 3px solid #2563eb; outline-offset: 3px; }
      .launcher svg { transition: transform 200ms cubic-bezier(.2,0,0,1), opacity 160ms; }
      .icon-close { position: absolute; opacity: 0; transform: rotate(-90deg); }
      .open .icon-chat { opacity: 0; transform: rotate(90deg); }
      .open .icon-close { opacity: 1; transform: none; }
      .badge {
        position: absolute; top: -2px; right: -2px; min-width: 20px; height: 20px; padding: 0 6px;
        border-radius: 10px; background: #dc2626; color: #fff; font: 600 12px/20px system-ui, sans-serif;
        box-sizing: border-box; text-align: center; box-shadow: 0 0 0 2px #fff;
      }
      .badge[hidden] { display: none; }
      .panel {
        position: fixed; right: 20px; bottom: 88px; z-index: 2147483000;
        width: 380px; height: min(640px, calc(100vh - 108px));
        border-radius: 16px; overflow: hidden; background: #fff;
        box-shadow: 0 0 0 1px rgba(0,0,0,.06), 0 16px 48px rgba(0,0,0,.18);
        transform-origin: bottom right; animation: relay-in 180ms cubic-bezier(.2,0,0,1);
      }
      .panel[hidden] { display: none; }
      iframe { width: 100%; height: 100%; border: 0; display: block; }
      @keyframes relay-in { from { opacity: 0; transform: translateY(8px) scale(.98); } }
      @media (max-width: 480px) {
        .panel { inset: 0; width: 100%; height: 100%; border-radius: 0; }
        .open .launcher { display: none; }
      }
      @media (prefers-reduced-motion: reduce) {
        .launcher, .launcher svg { transition: none; }
        .panel { animation: none; }
      }
    </style>
    <div class="wrap">
      <div class="panel" hidden></div>
      <button class="launcher" type="button" aria-label="Abrir chat" aria-expanded="false">
        <svg class="icon-chat" width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor"
             stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>
        </svg>
        <svg class="icon-close" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor"
             stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="m6 9 6 6 6-6"/>
        </svg>
        <span class="badge" hidden></span>
      </button>
    </div>`;

  const wrap = root.querySelector('.wrap') as HTMLDivElement;
  const panel = root.querySelector('.panel') as HTMLDivElement;
  const launcher = root.querySelector('.launcher') as HTMLButtonElement;
  const badge = root.querySelector('.badge') as HTMLSpanElement;
  let frame: HTMLIFrameElement | null = null;
  let isOpen = false;

  function ensureFrame(): HTMLIFrameElement {
    if (!frame) {
      frame = document.createElement('iframe');
      frame.src = frameUrl;
      frame.title = 'Chat';
      frame.allow = '';
      // The widget needs scripts, same-origin storage (its token) and forms; nothing else
      frame.setAttribute('sandbox', 'allow-scripts allow-same-origin allow-forms');
      frame.referrerPolicy = 'origin';
      panel.appendChild(frame);
    }
    return frame;
  }

  function post(message: { type: string }): void {
    frame?.contentWindow?.postMessage(message, widgetOrigin);
  }

  function setOpen(open: boolean): void {
    isOpen = open;
    if (open) {
      ensureFrame();
    }
    panel.hidden = !open;
    wrap.classList.toggle('open', open);
    launcher.setAttribute('aria-expanded', String(open));
    launcher.setAttribute('aria-label', open ? 'Cerrar chat' : 'Abrir chat');
    post({ type: open ? 'relay:open' : 'relay:hidden' });
    if (open) {
      setUnread(0);
    }
  }

  function setUnread(count: number): void {
    const value = Number.isFinite(count) && count > 0 ? Math.min(Math.floor(count), 99) : 0;
    badge.hidden = value === 0;
    badge.textContent = value === 0 ? '' : String(value);
  }

  launcher.addEventListener('click', () => setOpen(!isOpen));

  window.addEventListener('message', (event: MessageEvent) => {
    if (event.origin !== widgetOrigin || !frame || event.source !== frame.contentWindow) {
      return;
    }
    const data = event.data as { type?: unknown; count?: unknown } | null;
    switch (data?.type) {
      case 'relay:ready':
        post({ type: isOpen ? 'relay:open' : 'relay:hidden' });
        break;
      case 'relay:unread':
        if (!isOpen) {
          setUnread(typeof data.count === 'number' ? data.count : 0);
        }
        break;
      case 'relay:close':
        setOpen(false);
        launcher.focus();
        break;
    }
  });

  function mount(): void {
    document.body.appendChild(host);
    // Load the iframe when the page is idle, so a returning visitor gets their unread count without clicking
    const idle = (w as Window & { requestIdleCallback?: (cb: () => void) => void })
      .requestIdleCallback;
    if (idle) {
      idle(() => ensureFrame());
    } else {
      setTimeout(() => ensureFrame(), 2000);
    }
  }

  if (document.body) {
    mount();
  } else {
    document.addEventListener('DOMContentLoaded', mount, { once: true });
  }

  w.Relay = { open: () => setOpen(true), close: () => setOpen(false) };
})();
