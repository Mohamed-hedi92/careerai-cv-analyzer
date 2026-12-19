import { t } from './i18n';
// Anzeige der aus einer Stellenanzeige extrahierten Anforderungen,
// getrennt nach Pflicht und optional, mit dem Beleg aus der Anzeige.

const CATEGORY_LABELS = {
  TECHNOLOGY: 'Technologie',
  EXPERIENCE: 'Erfahrung',
  EDUCATION: 'Abschluss',
  LANGUAGE: 'Sprache',
  SOFT_SKILL: 'Soft Skill',
  OTHER: 'Sonstiges',
};

function RequirementGroup({ title, items, compact }) {
  if (items.length === 0) {
    return null;
  }

  return (
    <div className="requirement-group">
      <h3>
        {title}
        <span className="copy-separator"> </span>
        <span className="requirement-count">{items.length}</span>
      </h3>

      <ul className="requirement-list">
        {items.map((item, index) => (
          <li key={`${item.requirement}-${index}`}>
            <div className="requirement-line">
              <strong>{item.requirement}</strong>
              <span className="requirement-category">
                {/* Unsichtbar, aber beim Kopieren dabei: sonst klebt die
                    Kategorie direkt am Text ("…QualifikationAbschluss"). */}
                <span className="copy-separator"> · </span>
                {t(CATEGORY_LABELS[item.category] || CATEGORY_LABELS.OTHER)}
              </span>
            </div>

            {!compact && item.evidence && (
              <q className="requirement-evidence">{item.evidence}</q>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

export default function RequirementList({ requirements, compact = false }) {
  const list = Array.isArray(requirements) ? requirements : [];
  const required = list.filter((item) => item.priority !== 'NICE_TO_HAVE');
  const optional = list.filter((item) => item.priority === 'NICE_TO_HAVE');

  if (list.length === 0) {
    return (
      <p className="editor-empty">
        {t("In der Anzeige wurden keine Anforderungen mit Beleg gefunden.")}
      </p>
    );
  }

  return (
    <div className={`requirements ${compact ? 'compact' : ''}`}>
      <RequirementGroup title={t("Pflicht")} items={required} compact={compact} />
      <RequirementGroup title={t("Optional")} items={optional} compact={compact} />
    </div>
  );
}
