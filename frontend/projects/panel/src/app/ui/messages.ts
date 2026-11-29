import { statusOf } from '../api/problem';

export const CONNECTION_MESSAGE = 'No pudimos conectar. Inténtalo de nuevo.';
export const RATE_LIMITED_MESSAGE = 'Demasiados intentos. Espera un minuto y vuelve a intentarlo.';
export const EXPIRED_LINK_MESSAGE = 'El enlace venció o ya se usó.';

/** The rate limit message for 429, otherwise the given fallback. */
export function failureMessage(error: unknown, fallback: string): string {
  return statusOf(error) === 429 ? RATE_LIMITED_MESSAGE : fallback;
}
