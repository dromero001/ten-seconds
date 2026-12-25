/** Cents, without going through a floating-point number; null if it is not an amount. */
export function cents(text: string): number | null {
  const parts = /^(\d{1,9})(?:[.,](\d{1,2}))?$/.exec(text.trim());
  return parts ? Number(parts[1] + (parts[2] ?? '').padEnd(2, '0')) : null;
}

export const compactIban = (text: string) => text.replace(/\s/g, '').toUpperCase();

export const groupedIban = (iban: string) => iban.replace(/(.{4})(?=.)/g, '$1 ');
