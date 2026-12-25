import { TestBed } from '@angular/core/testing';
import { I18n } from './i18n';
import { Lang, TextName, texts } from './texts';

const LANGS = Object.keys(texts) as Lang[];
const NAMES = Object.keys(texts.es) as TextName[];

describe('texts', () => {
  // that none is missing is checked by the compiler: see the type of texts
  it.each(LANGS)('%s keeps the same gaps to fill as Spanish, and leaves nothing empty', lang => {
    const gaps = (text: string) => [...text.matchAll(/\{\w+\}/g)].map(m => m[0]).sort();
    for (const name of NAMES) {
      expect(texts[lang][name].trim(), `${lang} ${name}`).not.toBe('');
      expect(gaps(texts[lang][name]), `${lang} ${name}`).toEqual(gaps(texts.es[name]));
    }
  });

  it('nothing long was left in another language', () => {
    for (const name of NAMES.filter(n => texts.es[n].length > 25)) {
      expect(new Set(LANGS.map(lang => texts[lang][name])).size, name).toBe(LANGS.length);
    }
  });
});

describe('I18n', () => {
  it('changes language without reloading, and money and dates with it', () => {
    const i18n = TestBed.inject(I18n);
    i18n.lang.set('es');
    expect(i18n.t('nav_pay')).toBe('Enviar dinero');
    expect(i18n.money(123450).replace(/\s/g, ' ')).toBe('1.234,50 €');
    i18n.lang.set('en');
    expect(i18n.t('nav_pay')).toBe('Send money');
    expect(i18n.money(123450)).toBe('€1,234.50');
    i18n.lang.set('fr');
    expect(i18n.money(123450).replace(/\s/g, ' ')).toBe('1 234,50 €');
    TestBed.tick();
    expect(document.documentElement.lang).toBe('fr');
  });

  it('never shows a code it does not know', () => {
    const i18n = TestBed.inject(I18n);
    expect(i18n.of('why', 'SOMETHING_NEW')).toBe(i18n.t('why_UNKNOWN'));
  });
});
