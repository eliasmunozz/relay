import { describe, expect, it } from 'vitest';
import { SLUG_PATTERN, suggestSlug } from './organization-rules';

describe('suggestSlug', () => {
  it('removes accents and joins words with dashes', () => {
    expect(suggestSlug('Café del Mar')).toBe('cafe-del-mar');
    expect(suggestSlug('Año Nuevo 2026')).toBe('ano-nuevo-2026');
  });

  it('collapses symbols and trims dashes at both ends', () => {
    expect(suggestSlug('  Tienda -- Ñandú!! ')).toBe('tienda-nandu');
  });

  it('returns an empty string when nothing usable remains', () => {
    expect(suggestSlug('¡¡!!')).toBe('');
  });

  it('caps the result at 40 characters without a trailing dash', () => {
    const slug = suggestSlug('Una organización con un nombre muy largo para probar el límite');
    expect(slug.length).toBeLessThanOrEqual(40);
    expect(slug.endsWith('-')).toBe(false);
    expect(SLUG_PATTERN.test(slug)).toBe(true);
  });
});
