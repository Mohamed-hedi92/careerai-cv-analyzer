import { t } from './i18n';
// Datenmodell-Hilfen für das CV-Profil: Feldkonfiguration der Listen,
// Validierung der persönlichen Angaben und Bereinigung vor dem Speichern.
//
// Listen von Texten (Kompetenzen, Aufgaben, Technologien, Themen) werden als
// mehrzeiliges Feld bearbeitet: eine Zeile pro Eintrag. Leere Zeilen und
// komplett leere Einträge entfernt normalizeProfileDraft() vor dem Speichern.

const EXPERIENCE_FIELDS = [
  { key: 'position', label: 'Position' },
  { key: 'company', label: 'Unternehmen' },
  { key: 'startDate', label: 'Beginn', half: true },
  { key: 'endDate', label: 'Ende (leer = heute)', half: true },
  { key: 'responsibilities', label: 'Aufgaben (eine pro Zeile)', type: 'lines' },
  { key: 'technologies', label: 'Technologien (eine pro Zeile)', type: 'lines' },
];

const EDUCATION_FIELDS = [
  { key: 'degree', label: 'Abschluss' },
  { key: 'fieldOfStudy', label: 'Fachrichtung' },
  { key: 'institution', label: 'Hochschule / Schule' },
  { key: 'startDate', label: 'Beginn', half: true },
  { key: 'endDate', label: 'Ende', half: true },
];

const TRAINING_FIELDS = [
  { key: 'title', label: 'Titel' },
  { key: 'institution', label: 'Anbieter' },
  { key: 'location', label: 'Ort' },
  { key: 'startDate', label: 'Beginn', half: true },
  { key: 'endDate', label: 'Ende', half: true },
  { key: 'topics', label: 'Themen (eines pro Zeile)', type: 'lines' },
  { key: 'practicalProject', label: 'Praxisprojekt', type: 'textarea' },
  { key: 'certificate', label: 'Zertifikat' },
];

const CERTIFICATION_FIELDS = [
  { key: 'name', label: 'Bezeichnung' },
  { key: 'issuer', label: 'Aussteller' },
  { key: 'date', label: 'Datum' },
];

const LANGUAGE_FIELDS = [
  { key: 'name', label: 'Sprache', half: true },
  { key: 'proficiency', label: 'Niveau (z. B. C1, Muttersprache)', half: true },
];

export const LIST_SECTIONS = [
  {
    key: 'experiences',
    title: 'Berufserfahrung',
    itemLabel: 'Position',
    fields: EXPERIENCE_FIELDS,
  },
  {
    key: 'education',
    title: 'Ausbildung',
    itemLabel: 'Ausbildung',
    fields: EDUCATION_FIELDS,
  },
  {
    key: 'trainings',
    title: 'Weiterbildungen',
    itemLabel: 'Weiterbildung',
    fields: TRAINING_FIELDS,
  },
  {
    key: 'certifications',
    title: 'Zertifizierungen',
    itemLabel: 'Zertifizierung',
    fields: CERTIFICATION_FIELDS,
  },
  {
    key: 'languages',
    title: 'Sprachkenntnisse',
    itemLabel: 'Sprache',
    fields: LANGUAGE_FIELDS,
  },
];

// Name ist Pflicht. E-Mail und Telefon werden nur geprüft, wenn sie
// ausgefüllt sind: Nicht jeder Lebenslauf enthält sie, und ein fehlender
// Wert darf das Speichern der übrigen Korrekturen nicht blockieren.
export function validatePersonalInfo(personalInfo = {}) {
  const errors = {};

  const fullName = (personalInfo.fullName || '').trim();
  const email = (personalInfo.email || '').trim();
  const phone = (personalInfo.phone || '').trim();

  if (!fullName) {
    errors.fullName = t("Bitte gib deinen Namen ein.");
  } else if (fullName.length < 2) {
    errors.fullName = t("Der Name muss mindestens 2 Zeichen enthalten.");
  }

  // Prüft die grundlegende E-Mail-Syntax, nicht die Existenz des Postfachs.
  const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

  if (email && !emailPattern.test(email)) {
    errors.email = t("Ungültige E-Mail-Adresse. Beispiel: name@example.com");
  }

  // Erlaubt internationale Schreibweisen mit +, Leerzeichen, Klammern und Bindestrichen.
  const phonePattern = /^\+?[0-9\s().-]+$/;
  const phoneDigits = phone.replace(/\D/g, '');

  if (
    phone &&
    (!phonePattern.test(phone) ||
      phoneDigits.length < 7 ||
      phoneDigits.length > 15)
  ) {
    errors.phone =
      t("Ungültige Telefonnummer. Beispiel: +49 151 12345678. Oder lass das Feld leer.");
  }

  return errors;
}

function cleanLines(value) {
  return (Array.isArray(value) ? value : [])
    .map((line) => (line ?? '').toString().trim())
    .filter(Boolean);
}

function isBlank(value) {
  if (Array.isArray(value)) {
    return value.length === 0;
  }
  return !(value ?? '').toString().trim();
}

function cleanItem(item, fields) {
  const cleaned = {};

  for (const field of fields) {
    const value = item?.[field.key];

    if (field.type === 'lines') {
      cleaned[field.key] = cleanLines(value);
    } else {
      const text = (value ?? '').toString().trim();
      cleaned[field.key] = text || null;
    }
  }

  return cleaned;
}

// Bereinigt den Entwurf vor dem Speichern: Leerzeilen raus, leere Einträge
// raus, leere Textfelder als null.
export function normalizeProfileDraft(draft) {
  const personalInfo = draft?.personalInfo || {};
  const normalized = {
    ...draft,
    personalInfo: {
      fullName: (personalInfo.fullName || '').trim() || null,
      email: (personalInfo.email || '').trim() || null,
      phone: (personalInfo.phone || '').trim() || null,
      location: (personalInfo.location || '').trim() || null,
    },
    professionalSummary: (draft?.professionalSummary || '').trim() || null,
    skills: cleanLines(draft?.skills),
  };

  for (const section of LIST_SECTIONS) {
    normalized[section.key] = (draft?.[section.key] || [])
      .map((item) => cleanItem(item, section.fields))
      .filter((item) => !Object.values(item).every(isBlank));
  }

  return normalized;
}


export function emptyItem(fields) {
  const item = {};
  for (const field of fields) {
    item[field.key] = field.type === 'lines' ? [] : '';
  }
  return item;
}
