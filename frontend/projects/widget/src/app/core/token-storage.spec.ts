import { describe, expect, it } from 'vitest';
import { KeyValueStorage, createTokenStorage, tokenStorageKey } from './token-storage';

const KEY = 'pk_abcdefghijklmnopqrstuvwxyz';

function blockedStorage(): KeyValueStorage {
  const blocked = (): never => {
    throw new DOMException('The operation is insecure.', 'SecurityError');
  };
  return { getItem: blocked, setItem: blocked, removeItem: blocked };
}

describe('createTokenStorage', () => {
  it('keeps the token in storage under relay.token.{publicKey}', () => {
    const storage = new Map<string, string>();
    const kv: KeyValueStorage = {
      getItem: (key) => storage.get(key) ?? null,
      setItem: (key, value) => void storage.set(key, value),
      removeItem: (key) => void storage.delete(key),
    };

    const tokens = createTokenStorage(KEY, kv);
    tokens.write('visitor-1');

    expect(tokenStorageKey(KEY)).toBe(`relay.token.${KEY}`);
    expect(storage.get(`relay.token.${KEY}`)).toBe('visitor-1');
    expect(createTokenStorage(KEY, kv).read()).toBe('visitor-1');

    tokens.clear();
    expect(storage.has(`relay.token.${KEY}`)).toBe(false);
    expect(tokens.read()).toBeNull();
  });

  it('keeps the token in memory when every storage access throws', () => {
    const tokens = createTokenStorage(KEY, blockedStorage());

    expect(tokens.read()).toBeNull();
    expect(() => tokens.write('visitor-2')).not.toThrow();
    expect(tokens.read()).toBe('visitor-2');
    expect(() => tokens.clear()).not.toThrow();
    expect(tokens.read()).toBeNull();
  });

  it('keeps the token in memory when there is no storage at all', () => {
    const tokens = createTokenStorage(KEY, null);

    tokens.write('visitor-3');

    expect(tokens.read()).toBe('visitor-3');
  });
});
