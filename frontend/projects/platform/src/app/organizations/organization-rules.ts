export const NAME_MAX_LENGTH = 120;
export const SLUG_MIN_LENGTH = 3;
export const SLUG_MAX_LENGTH = 40;
export const SLUG_PATTERN = /^[a-z0-9]+(-[a-z0-9]+)*$/;

/** Suggests an identifier from a name: ASCII lowercase words joined by dashes. */
export function suggestSlug(name: string): string {
  return name
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, SLUG_MAX_LENGTH)
    .replace(/-+$/, '');
}

/** Copy of the suspend and reactivate confirmations, shared by the list and the detail page. */
export const SUSPEND_MESSAGE =
  'Nadie podrá entrar al panel y el widget dejará de cargar en sus tiendas. Los datos se conservan.';
export const REACTIVATE_MESSAGE =
  'Quienes trabajan en ella podrán volver a entrar al panel y el widget volverá a cargar.';
