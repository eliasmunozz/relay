const RUT_SHAPE = /^(\d{7,8})-?([0-9K])$/;

/** Module 11 check digit of a RUT body (the digits without the verifier). */
export function rutCheckDigit(body: string): string {
  let sum = 0;
  let factor = 2;
  for (let i = body.length - 1; i >= 0; i--) {
    sum += Number(body.charAt(i)) * factor;
    factor = factor === 7 ? 2 : factor + 1;
  }
  const rest = 11 - (sum % 11);
  if (rest === 11) {
    return '0';
  }
  return rest === 10 ? 'K' : String(rest);
}

/**
 * The RUT as "12345678-5" when it is well formed and its check digit is right, or null. Dots, spaces and the dash
 * are optional, so "11.111.111-1", "11111111-1" and "111111111" are the same RUT.
 */
export function normalizeRut(input: string): string | null {
  const cleaned = input.replace(/[.\s]/g, '').toUpperCase();
  const match = RUT_SHAPE.exec(cleaned);
  if (match === null) {
    return null;
  }
  const body = match[1];
  const digit = match[2];
  return rutCheckDigit(body) === digit ? `${body}-${digit}` : null;
}

export function isValidRut(input: string): boolean {
  return normalizeRut(input) !== null;
}
