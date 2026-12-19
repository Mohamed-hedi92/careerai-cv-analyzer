import { t } from './i18n';

/**
 * PDF upload field with our own button text. The browser's file input
 * labels its button in the browser's language ("Datei auswählen" in a
 * German Chrome), whatever language the app is set to.
 */
export default function FilePicker({ label, accept, file, onChange, inputKey }) {
  return (
    <label className="label">
      {label}
      <span className="file-picker">
        <input
          key={inputKey}
          type="file"
          accept={accept}
          className="visually-hidden"
          onChange={(event) => onChange(event.target.files?.[0] || null)}
        />
        <span className="file-picker-button" aria-hidden="true">
          {t('Datei auswählen')}
        </span>
        <span className="file-picker-name">
          {file ? file.name : t('Keine Datei ausgewählt')}
        </span>
      </span>
    </label>
  );
}
