/**
 * Up to two letters for an avatar or the organization button: the first letters of the first two words that start
 * with a letter ("Tienda Prueba 2" → "TP"), or the first two letters of a single word.
 */
export function initialsOf(name: string): string {
  const words = name
    .trim()
    .split(/\s+/)
    .filter((word) => /^\p{L}/u.test(word));
  if (words.length === 0) {
    return Array.from(name.trim()).slice(0, 2).join('').toLocaleUpperCase('es') || '?';
  }
  if (words.length === 1) {
    return Array.from(words[0]).slice(0, 2).join('').toLocaleUpperCase('es');
  }
  return `${Array.from(words[0])[0]}${Array.from(words[1])[0]}`.toLocaleUpperCase('es');
}
