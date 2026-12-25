import { Injectable, computed, effect, isDevMode, signal } from '@angular/core';
import { Lang, TextName, texts } from './texts';

const LOCALE: Record<Lang, string> = { es: 'es-ES', eu: 'eu-ES', en: 'en-IE', fr: 'fr-FR' };

@Injectable({ providedIn: 'root' })
export class I18n {
  readonly lang = signal<Lang>(firstLanguage());
  private readonly locale = computed(() => LOCALE[this.lang()]);

  constructor() {
    effect(() => {
      document.documentElement.lang = this.lang();
      try {
        localStorage.setItem('lang', this.lang());
      } catch { /* it will be chosen again */ }
    });
  }

  /** A hole left unfilled is a mistake of ours: nothing is shown in its place, and while developing the console says so. */
  t(name: TextName, values: Record<string, string | number> = {}): string {
    return texts[this.lang()][name].replace(/\{(\w+)\}/g, (_, key: string) => {
      if (!(key in values)) {
        if (isDevMode()) console.warn(`the text ${name} needs a value for {${key}}`);
        return '';
      }
      return String(values[key]);
    });
  }

  /** The text for a code of the bank. One we do not know is said in general terms, never shown as a code. */
  of(prefix: string, code: string | null | undefined, values?: Record<string, string | number>): string {
    const name = `${prefix}_${code}`;
    return this.t(name in texts.es ? name as TextName : 'why_UNKNOWN', values);
  }

  money(cents: number): string {
    return new Intl.NumberFormat(this.locale(), { style: 'currency', currency: 'EUR', useGrouping: 'always' }).format(cents / 100);
  }

  dateTime(instant: string): string {
    return new Intl.DateTimeFormat(this.locale(), { dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(instant));
  }
}

function firstLanguage(): Lang {
  let chosen: string | null = null;
  try {
    chosen = localStorage.getItem('lang');
  } catch { /* the browser's, then */ }
  const wanted = [chosen, ...navigator.languages.map(l => l.slice(0, 2))];
  return wanted.find((l): l is Lang => l !== null && l in texts) ?? 'en';
}
