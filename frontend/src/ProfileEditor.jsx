// Bearbeitungsformular für ein komplettes CV-Profil.

import { LIST_SECTIONS, emptyItem } from './profileModel';
import { t } from './i18n';

function FieldInput({ field, value, onChange, idPrefix }) {
  const id = `${idPrefix}-${field.key}`;

  if (field.type === 'lines') {
    return (
      <label className="label editor-field" htmlFor={id}>
        {t(field.label)}
        <textarea
          id={id}
          className="textarea"
          rows={4}
          value={(Array.isArray(value) ? value : []).join('\n')}
          onChange={(e) => onChange(e.target.value.split('\n'))}
        />
      </label>
    );
  }

  if (field.type === 'textarea') {
    return (
      <label className="label editor-field" htmlFor={id}>
        {t(field.label)}
        <textarea
          id={id}
          className="textarea"
          rows={3}
          value={value ?? ''}
          onChange={(e) => onChange(e.target.value)}
        />
      </label>
    );
  }

  return (
    <label
      className={`label editor-field ${field.half ? 'half' : ''}`}
      htmlFor={id}
    >
      {t(field.label)}
      <input
        id={id}
        className="textarea"
        type="text"
        value={value ?? ''}
        onChange={(e) => onChange(e.target.value)}
      />
    </label>
  );
}

function ListSectionEditor({ section, items, onChange }) {
  function updateItem(index, key, value) {
    onChange(
      items.map((item, i) => (i === index ? { ...item, [key]: value } : item))
    );
  }

  function removeItem(index) {
    onChange(items.filter((_, i) => i !== index));
  }

  function addItem() {
    onChange([...items, emptyItem(section.fields)]);
  }

  return (
    <fieldset className="editor-section">
      <legend>{t(section.title)}</legend>

      {items.length === 0 && (
        <p className="editor-empty">{t("Noch keine Einträge.")}</p>
      )}

      {items.map((item, index) => (
        <div className="editor-item" key={index}>
          <div className="editor-item-header">
            <span>
              {t(section.itemLabel)} {index + 1}
            </span>

            <button
              type="button"
              className="text-button danger"
              onClick={() => removeItem(index)}
            >
              {t("Entfernen")}
            </button>
          </div>

          <div className="editor-grid">
            {section.fields.map((field) => (
              <FieldInput
                key={field.key}
                field={field}
                value={item?.[field.key]}
                idPrefix={`${section.key}-${index}`}
                onChange={(value) => updateItem(index, field.key, value)}
              />
            ))}
          </div>
        </div>
      ))}

      <button type="button" className="text-button" onClick={addItem}>
        + {t('{label} hinzufügen', { label: t(section.itemLabel) })}
      </button>
    </fieldset>
  );
}

export default function ProfileEditor({ draft, errors, onChange }) {
  const personalInfo = draft?.personalInfo || {};

  function updatePersonalInfo(key, value) {
    onChange({ ...draft, personalInfo: { ...personalInfo, [key]: value } });
  }

  const personalFields = [
    { key: 'fullName', label: t("Name"), type: 'text' },
    { key: 'email', label: t("E-Mail"), type: 'email' },
    { key: 'phone', label: t("Telefon"), type: 'tel' },
    { key: 'location', label: t("Standort"), type: 'text' },
  ];

  return (
    <div className="profile-editor">
      <fieldset className="editor-section">
        <legend>{t("Persönliche Informationen")}</legend>

        <div className="editor-grid">
          {personalFields.map((field) => (
            <label
              key={field.key}
              className="label editor-field half"
              htmlFor={`personal-${field.key}`}
            >
              {t(field.label)}
              <input
                id={`personal-${field.key}`}
                className="textarea"
                type={field.type}
                value={personalInfo[field.key] || ''}
                onChange={(e) => updatePersonalInfo(field.key, e.target.value)}
                aria-invalid={errors[field.key] ? true : undefined}
                aria-describedby={errors[field.key] ? `personal-${field.key}-error` : undefined}
              />
              {errors[field.key] && (
                <span className="field-error" id={`personal-${field.key}-error`}>{errors[field.key]}</span>
              )}
            </label>
          ))}
        </div>
      </fieldset>

      <fieldset className="editor-section">
        <legend>{t("Berufliches Profil")}</legend>

        <textarea
          className="textarea"
          rows={4}
          aria-label={t("Berufliches Profil")}
          value={draft?.professionalSummary || ''}
          onChange={(e) =>
            onChange({ ...draft, professionalSummary: e.target.value })
          }
        />
      </fieldset>

      <fieldset className="editor-section">
        <legend>{t("Technische Kompetenzen")}</legend>

        <label className="label editor-field" htmlFor="skills">
          {t("Eine Kompetenz pro Zeile")}
          <textarea
            id="skills"
            className="textarea"
            rows={6}
            value={(draft?.skills || []).join('\n')}
            onChange={(e) =>
              onChange({ ...draft, skills: e.target.value.split('\n') })
            }
          />
        </label>
      </fieldset>

      {LIST_SECTIONS.map((section) => (
        <ListSectionEditor
          key={section.key}
          section={section}
          items={draft?.[section.key] || []}
          onChange={(items) => onChange({ ...draft, [section.key]: items })}
        />
      ))}
    </div>
  );
}
