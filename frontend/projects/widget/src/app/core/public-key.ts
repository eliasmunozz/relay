const PUBLIC_KEY_PATH = /^\/c\/(pk_[A-Za-z0-9_-]{20,64})\/?$/;

/** The channel public key from the iframe path `/c/{publicKey}`, or null when the path does not carry a valid one. */
export function parsePublicKey(pathname: string): string | null {
  const match = PUBLIC_KEY_PATH.exec(pathname);
  return match === null ? null : match[1];
}
