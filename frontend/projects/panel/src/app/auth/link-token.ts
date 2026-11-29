/**
 * Reads the token of an emailed link: `/restablecer#t=<token>`. The token lives in the fragment,
 * so the browser never sends it to the server in the URL.
 */
export function tokenFromFragment(fragment: string | null): string | null {
  const entry = fragment?.split('&').find((part) => part.startsWith('t='));
  const raw = entry?.slice('t='.length) ?? '';
  if (raw.length === 0) {
    return null;
  }
  try {
    return decodeURIComponent(raw);
  } catch {
    return null;
  }
}
