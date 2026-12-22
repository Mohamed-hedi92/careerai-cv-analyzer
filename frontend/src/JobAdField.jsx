import { locale, t } from './i18n';

// Das eine Stellenanzeigen-Feld für Analyse, Anforderungen und Anschreiben.
// Alle drei Seiten zeigen denselben Text, darum steht der Hinweis darunter.
export default function JobAdField({ value, onChange, maxLength, rows = 10 }) {
  return (
    <label className="label">
      {t("Stellenanzeige")}

      <textarea
        rows={rows}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        maxLength={maxLength}
        placeholder={t("Füge hier den vollständigen Text der Stellenanzeige ein...")}
        className="textarea"
      />

      <span className="char-counter">
        {value.trim()
          ? t("Gilt für Analyse, Anforderungen und Anschreiben.") + ' · '
          : ''}
        {value.length.toLocaleString(locale())} /{' '}
        {maxLength.toLocaleString(locale())}{' '}{t("Zeichen")}
      </span>
    </label>
  );
}
