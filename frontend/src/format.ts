import type { Occasion } from './api';

export const OCCASIONS: { value: Occasion; label: string; plural: string }[] = [
  { value: 'HOLIDAY', label: 'Holiday', plural: 'Holidays' },
  { value: 'BIRTHDAY', label: 'Birthday', plural: 'Birthdays' },
  { value: 'OTHER', label: 'Other', plural: 'Other' },
];

export function occasionLabel(o: Occasion): string {
  return OCCASIONS.find((x) => x.value === o)?.label ?? o;
}

/** Parses a yyyy-mm-dd date as a local calendar date (not UTC midnight). */
function parseDate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function formatDate(iso: string | null): string | null {
  if (!iso) return null;
  return parseDate(iso).toLocaleDateString(undefined, { month: 'long', day: 'numeric', year: 'numeric' });
}

export function countdown(iso: string | null): { text: string; soon: boolean; past: boolean } | null {
  if (!iso) return null;
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const days = Math.round((parseDate(iso).getTime() - today.getTime()) / 86_400_000);
  if (days === 0) return { text: 'Today!', soon: true, past: false };
  if (days === 1) return { text: 'Tomorrow', soon: true, past: false };
  if (days > 1) return { text: `in ${days} days`, soon: days <= 14, past: false };
  if (days === -1) return { text: 'Yesterday', soon: false, past: true };
  return { text: `${-days} days ago`, soon: false, past: true };
}

const money = new Intl.NumberFormat(undefined, { style: 'currency', currency: 'USD' });
export function formatPrice(price: number | null): string | null {
  return price == null ? null : money.format(price);
}

/** Only render links that are plain http(s) URLs. */
export function safeUrl(url: string | null): string | null {
  if (!url) return null;
  return /^https?:\/\//i.test(url) ? url : null;
}

export function hostOf(url: string): string {
  try {
    return new URL(url).hostname.replace(/^www\./, '');
  } catch {
    return url;
  }
}
