import { t } from './i18n';

const LANGUAGES = [
  { code: 'de', label: 'DE', name: 'Deutsch' },
  { code: 'en', label: 'EN', name: 'English' },
];

/** Two-button switch for the interface language. */
export default function LanguageSwitch({ language, onChange }) {
  return (
    <div className="language-switch" role="group" aria-label={t('Sprache der Oberfläche')}>
      {LANGUAGES.map((option) => (
        <button
          key={option.code}
          type="button"
          lang={option.code}
          aria-label={option.name}
          aria-pressed={language === option.code}
          onClick={() => onChange(option.code)}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
}
