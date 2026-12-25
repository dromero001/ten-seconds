import { en } from './en';
import { es } from './es';
import { eu } from './eu';
import { fr } from './fr';

export type Lang = 'es' | 'eu' | 'en' | 'fr';
export type TextName = keyof typeof es;

/** A text missing in any language, or one too many, does not compile. */
export const texts: Record<Lang, Record<TextName, string>> = { es, eu, en, fr };

export const languages: { lang: Lang; name: string }[] = [
  { lang: 'es', name: 'Español' }, { lang: 'eu', name: 'Euskara' }, { lang: 'en', name: 'English' }, { lang: 'fr', name: 'Français' },
];

/** Written without a speaker having reviewed them yet; the page says so. */
export const notReviewed: Lang[] = ['eu', 'fr'];
