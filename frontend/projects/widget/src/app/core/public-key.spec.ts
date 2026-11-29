import { describe, expect, it } from 'vitest';
import { parsePublicKey } from './public-key';

describe('parsePublicKey', () => {
  it.each([
    ['/c/pk_abcdefghijklmnopqrstuvwxyz', 'pk_abcdefghijklmnopqrstuvwxyz'],
    ['/c/pk_abcdefghijklmnopqrstuvwxyz/', 'pk_abcdefghijklmnopqrstuvwxyz'],
    ['/c/pk_AB-_0123456789abcdefghij', 'pk_AB-_0123456789abcdefghij'],
  ])('reads the key from %s', (path, key) => {
    expect(parsePublicKey(path)).toBe(key);
  });

  it.each([
    '/',
    '/c/',
    '/c/pk_short',
    '/c/sk_abcdefghijklmnopqrstuvwxyz',
    '/c/pk_abcdefghijklmnopqrstuvwxyz/extra',
    '/c/pk_abcdefghijklmnopqrstuvwxyz?x=1',
    '/c/pk_abc.def.ghijklmnopqrstuvwxyz',
    '/c/pk_' + 'a'.repeat(65),
  ])('rejects %s', (path) => {
    expect(parsePublicKey(path)).toBeNull();
  });
});
