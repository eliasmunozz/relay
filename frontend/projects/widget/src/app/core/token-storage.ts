/** The part of the Web Storage API the widget uses. */
export interface KeyValueStorage {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
  removeItem(key: string): void;
}

export interface TokenStorage {
  read(): string | null;
  write(token: string): void;
  clear(): void;
}

export function tokenStorageKey(publicKey: string): string {
  return `relay.token.${publicKey}`;
}

/** localStorage, or null when the browser blocks it (third-party iframes, privacy modes). */
function localStorageOrNull(): KeyValueStorage | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

/**
 * Keeps the visitor token for one channel. It is read once and written through to localStorage; every storage access
 * is guarded, so when storage is blocked or throws the token lives in memory for this page only.
 */
export function createTokenStorage(
  publicKey: string,
  storage: KeyValueStorage | null = localStorageOrNull(),
): TokenStorage {
  const key = tokenStorageKey(publicKey);
  let token: string | null = null;
  try {
    token = storage?.getItem(key) ?? null;
  } catch {
    token = null;
  }

  return {
    read: () => token,
    write(next: string) {
      token = next;
      try {
        storage?.setItem(key, next);
      } catch {
        // Memory only.
      }
    },
    clear() {
      token = null;
      try {
        storage?.removeItem(key);
      } catch {
        // Nothing stored to remove.
      }
    },
  };
}
