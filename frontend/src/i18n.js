import EN from './i18n.en.json';

// German is written in the code; English comes from i18n.en.json, keyed by
// the German text. t('Konto') returns 'Account' when English is active.
const STORAGE_KEY = 'careerai.language';

function initialLanguage() {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    if (stored === 'de' || stored === 'en') {
      return stored;
    }
  } catch {
    // Storage blocked: fall back to the browser language.
  }
  return (navigator.language || 'de').toLowerCase().startsWith('de') ? 'de' : 'en';
}

let language = initialLanguage();
document.documentElement.lang = language;

export function getLanguage() {
  return language;
}

export function setLanguage(next) {
  language = next === 'en' ? 'en' : 'de';
  document.documentElement.lang = language;
  try {
    localStorage.setItem(STORAGE_KEY, language);
  } catch {
    // Not remembered; the choice still applies to this visit.
  }
}

/** Locale for dates and numbers. */
export function locale() {
  return language === 'en' ? 'en-GB' : 'de-DE';
}

/** Translates a German UI text; {name} placeholders are filled from vars. */
export function t(text, vars) {
  let result = language === 'en' ? (EN[text] ?? text) : text;
  if (vars) {
    result = result.replace(/\{(\w+)\}/g, (match, key) => (key in vars ? String(vars[key]) : match));
  }
  return result;
}
