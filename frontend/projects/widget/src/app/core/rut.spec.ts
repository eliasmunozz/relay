import { describe, expect, it } from 'vitest';
import { isValidRut, normalizeRut, rutCheckDigit } from './rut';

describe('RUT validation', () => {
  it.each([
    '11.111.111-1',
    '11111111-1',
    '111111111',
    '12.345.678-5',
    '9.000.008-K',
    '9000008-k',
    ' 12.345.678-5 ',
  ])('accepts %s', (rut) => {
    expect(isValidRut(rut)).toBe(true);
  });

  it.each([
    '11.111.111-2',
    '12.345.678-K',
    '9.000.008-0',
    '1-9',
    '11.111.11-1A',
    '',
    '12.345.678-5-5',
  ])('rejects %s', (rut) => {
    expect(isValidRut(rut)).toBe(false);
  });

  it('computes the module 11 check digit, including K and 0', () => {
    expect(rutCheckDigit('11111111')).toBe('1');
    expect(rutCheckDigit('12345678')).toBe('5');
    expect(rutCheckDigit('9000008')).toBe('K');
    expect(rutCheckDigit('7123456')).toBe('8');
    expect(rutCheckDigit('9000002')).toBe('0');
  });

  it('normalizes to digits, dash and check digit', () => {
    expect(normalizeRut('11.111.111-1')).toBe('11111111-1');
    expect(normalizeRut('9.000.008-k')).toBe('9000008-K');
    expect(normalizeRut('11.111.111-2')).toBeNull();
  });
});
