const COUNT = new Intl.NumberFormat('es-CL');

/** A count with the Spanish thousands separator: 1200 becomes "1.200". */
export function formatCount(value: number): string {
  return COUNT.format(value);
}

/** The share of a total, rounded: "42%". A total of zero makes every share "0%". */
export function formatShare(value: number, total: number): string {
  const share = total > 0 ? Math.round((value / total) * 100) : 0;
  return `${share}%`;
}

/** A bar's length as a percentage of the largest value. */
export function barPercent(value: number, max: number): number {
  return max > 0 ? (value / max) * 100 : 0;
}

/** Columns show at most this many x labels; past it, only every Nth one is written. */
export const MAX_COLUMN_LABELS = 8;

/** Every how many columns an x label is written, so the labels do not collide. */
export function labelStep(count: number): number {
  return count > MAX_COLUMN_LABELS ? Math.ceil(count / MAX_COLUMN_LABELS) : 1;
}
