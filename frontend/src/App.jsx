
import { useEffect, useState } from 'react';
import './App.css';
import Auth from './Auth';
import { apiFetch } from './api';

const API_URL = 'http://localhost:8080/api/analysis';
const PROFILE_API_URL = 'http://localhost:8080/api/cv-profiles';
const AUTH_API_URL = 'http://localhost:8080/api/auth';
const COVER_LETTER_API_URL = 'http://localhost:8080/api/cover-letters';

const modules = [
  {
    id: 'analyzer',
    icon: '⌕',
    title: 'CV Analyzer',
    description: 'Lebenslauf mit Stellenanzeigen vergleichen.',
    status: 'Verfügbar',
    available: true,
  },
  {
    id: 'extractor',
    icon: '⚙',
    title: 'Job Requirement Extractor',
    description: 'Anforderungen aus Stellenanzeigen extrahieren.',
    status: 'Geplant',
    available: false,
  },
  {
    id: 'cover-letter',
    icon: '✉',
    title: 'Cover Letter Generator',
    description: 'Individuelle Anschreiben aus deinem bestätigten Profil erstellen.',
    status: 'Verfügbar',
    available: true,
  },
  {
    id: 'interview',
    icon: '◤',
    title: 'Interview Coach',
    description: 'Vorstellungsgespräche gezielt vorbereiten.',
    status: 'Geplant',
    available: false,
  },
];

const COVER_LETTER_MAX_JOB_AD_LENGTH = 10000;

const REVIEW_STATUS_LABELS = {
  PENDING: 'Prüfung ausstehend',
  CONFIRMED: 'Bestätigt',
};

// Liest eine Fehlermeldung aus der Antwort, egal ob das Backend JSON
// ({ error } / { message } / { detail }) oder reinen Text schickt.
async function readErrorMessage(response, fallback) {
  const text = await response.text().catch(() => '');

  if (!text) {
    return fallback;
  }

  try {
    const data = JSON.parse(text);
    return data.error || data.message || data.detail || fallback;
  } catch {
    return text;
  }
}

function validatePersonalInfo(personalInfo = {}) {
  const errors = {};

  const fullName = (personalInfo.fullName || '').trim();
  const email = (personalInfo.email || '').trim();
  const phone = (personalInfo.phone || '').trim();
  const location = (personalInfo.location || '').trim();

  if (!fullName) {
    errors.fullName = 'Bitte gib deinen Namen ein.';
  } else if (fullName.length < 2) {
    errors.fullName = 'Der Name muss mindestens 2 Zeichen enthalten.';
  }

  // Prüft die grundlegende E-Mail-Syntax, nicht die Existenz des Postfachs.
  const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

  if (!email) {
    errors.email = 'Bitte gib deine E-Mail-Adresse ein.';
  } else if (!emailPattern.test(email)) {
    errors.email = 'Ungültige E-Mail-Adresse. Beispiel: name@gmail.com';
  }

  // Erlaubt internationale Schreibweisen mit +, Leerzeichen, Klammern und Bindestrichen.
  const phonePattern = /^\+?[0-9\s().-]+$/;
  const phoneDigits = phone.replace(/\D/g, '');

  if (!phone) {
    errors.phone = 'Bitte gib deine Telefonnummer ein.';
  } else if (
    !phonePattern.test(phone) ||
    phoneDigits.length < 7 ||
    phoneDigits.length > 15
  ) {
    errors.phone = 'Ungültige Telefonnummer. Beispiel: +49 151 12345678';
  }

  if (!location) {
    errors.location = 'Bitte gib deinen Standort ein.';
  }

  return errors;
}

export default function App() {
  const [activePage, setActivePage] = useState('dashboard');

  // Authentifizierung
  const [user, setUser] = useState(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [logoutLoading, setLogoutLoading] = useState(false);
  const [logoutError, setLogoutError] = useState('');

  // CV Analyzer
  const [file, setFile] = useState(null);
  const [jobAd, setJobAd] = useState('');
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  // CV Profile
  const [profileFile, setProfileFile] = useState(null);
  const [profileData, setProfileData] = useState(null);
  const [profileId, setProfileId] = useState(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const [profileError, setProfileError] = useState('');
  const [profileDraft, setProfileDraft] = useState(null);
  const [editingPersonalInfo, setEditingPersonalInfo] = useState(false);
  const [profileSaving, setProfileSaving] = useState(false);
  const [profileConfirming, setProfileConfirming] = useState(false);

  // Cover Letter
  const [coverJobAd, setCoverJobAd] = useState('');
  const [coverLanguage, setCoverLanguage] = useState('de');
  const [coverLetter, setCoverLetter] = useState('');
  const [coverLoading, setCoverLoading] = useState(false);
  const [coverError, setCoverError] = useState('');
  const [coverCopied, setCoverCopied] = useState(false);

  const profileConfirmed = profileData?.reviewStatus === 'CONFIRMED';

  const personalInfoErrors = editingPersonalInfo
    ? validatePersonalInfo(profileDraft?.personalInfo || {})
    : {};

  const hasPersonalInfoErrors =
    Object.keys(personalInfoErrors).length > 0;

  // Beim Start prüfen, ob bereits eine gültige Session existiert
  useEffect(() => {
    let active = true;

    async function checkSession() {
      try {
        const response = await apiFetch(`${AUTH_API_URL}/me`);

        if (!response.ok) {
          if (active) {
            setUser(null);
          }
          return;
        }

        const data = await response.json();

        if (active) {
          setUser(data);
        }
      } catch {
        if (active) {
          setUser(null);
        }
      } finally {
        if (active) {
          setAuthLoading(false);
        }
      }
    }

    checkSession();

    return () => {
      active = false;
    };
  }, []);

  // Nach erfolgreicher Anmeldung den Benutzer übernehmen
  function handleAuthSuccess(data) {
    setUser(data);
    setLogoutError('');
    setError('');
    setActivePage('dashboard');
  }

  // Benutzer abmelden
  async function handleLogout() {
    setLogoutLoading(true);
    setLogoutError('');

    try {
      const response = await apiFetch(`${AUTH_API_URL}/logout`, {
        method: 'POST',
      });

      if (!response.ok) {
        throw new Error('Abmeldung fehlgeschlagen.');
      }

      setUser(null);

      // Benutzerbezogene Daten aus dem Frontend zurücksetzen
      setActivePage('dashboard');

      setFile(null);
      setJobAd('');
      setResult(null);
      setError('');

      setProfileFile(null);
      setProfileData(null);
      setProfileDraft(null);
      setProfileId(null);
      setProfileError('');
      setEditingPersonalInfo(false);

      setCoverJobAd('');
      setCoverLanguage('de');
      setCoverLetter('');
      setCoverError('');
      setCoverCopied(false);
    } catch (err) {
      setLogoutError(
        err.message || 'Beim Abmelden ist ein Fehler aufgetreten.'
      );
    } finally {
      setLogoutLoading(false);
    }
  }

  // CV Analyzer request
  async function handleSubmit(e) {
    e.preventDefault();

    setError('');
    setResult(null);

    if (!file) {
      setError('Bitte lade deinen Lebenslauf als PDF hoch.');
      return;
    }

    if (!jobAd.trim()) {
      setError('Bitte füge die Stellenanzeige ein.');
      return;
    }

    const formData = new FormData();
    formData.append('cv', file);
    formData.append('jobAd', jobAd);

    setLoading(true);

    try {
      const res = await apiFetch(API_URL, {
        method: 'POST',
        body: formData,
      });

      const data = await res.json().catch(() => ({}));

      if (!res.ok) {
        throw new Error(
          data.error || data.message || 'Ein Fehler ist aufgetreten.'
        );
      }

      setResult(data);
    } catch (err) {
      setError(err.message || 'Die Analyse ist fehlgeschlagen.');
    } finally {
      setLoading(false);
    }
  }

  // CV-Profil extrahieren
  async function handleProfileUpload(e) {
    e.preventDefault();

    setProfileError('');
    setProfileData(null);
    setProfileId(null);

    if (!profileFile) {
      setProfileError('Bitte lade deinen Lebenslauf als PDF hoch.');
      return;
    }

    if (profileFile.type !== 'application/pdf') {
      setProfileError('Bitte verwende eine PDF-Datei.');
      return;
    }

    const formData = new FormData();
    formData.append('cv', profileFile);

    setProfileLoading(true);

    try {
      const res = await apiFetch(`${PROFILE_API_URL}/extract`, {
        method: 'POST',
        body: formData,
      });

      const data = await res.json().catch(() => ({}));

      if (!res.ok) {
        throw new Error(
          data.error ||
            data.message ||
            'CV-Extraktion fehlgeschlagen.'
        );
      }

      setProfileId(data.id);
      setProfileData(data.profile);
      setProfileDraft(data.profile);

      // Ein neues Profil gehört zu einem anderen Lebenslauf.
      setCoverLetter('');
      setCoverError('');
    } catch (err) {
      setProfileError(
        err.message || 'Beim Extrahieren ist ein Fehler aufgetreten.'
      );
    } finally {
      setProfileLoading(false);
    }
  }

  // Persönliche Informationen bearbeiten
  function startPersonalInfoEdit() {
    setProfileDraft((current) => ({
      ...current,
      personalInfo: {
        ...(current?.personalInfo || profileData?.personalInfo || {}),
      },
    }));

    setEditingPersonalInfo(true);
    setProfileError('');
  }

  function cancelPersonalInfoEdit() {
    setProfileDraft((current) => ({
      ...current,
      personalInfo: { ...(profileData?.personalInfo || {}) },
    }));

    setEditingPersonalInfo(false);
    setProfileError('');
  }

  function updatePersonalInfo(field, value) {
    setProfileDraft((current) => ({
      ...current,
      personalInfo: {
        ...(current?.personalInfo || {}),
        [field]: value,
      },
    }));
  }

  // Persönliche Informationen speichern
  async function savePersonalInfo() {
    if (!profileId || !profileDraft) {
      setProfileError('Das Profil konnte nicht gefunden werden.');
      return;
    }

    const errors = validatePersonalInfo(
      profileDraft.personalInfo || {}
    );

    if (Object.keys(errors).length > 0) {
      setProfileError(
        'Bitte korrigiere zuerst die markierten Eingaben.'
      );
      return;
    }

    setProfileSaving(true);
    setProfileError('');

    try {
      const res = await apiFetch(`${PROFILE_API_URL}/${profileId}`, {
        method: 'PUT',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify(profileDraft),
      });

      const data = await res.json().catch(() => ({}));

      if (!res.ok) {
        throw new Error(
          data.error ||
            data.message ||
            'Profil konnte nicht gespeichert werden.'
        );
      }

      setProfileData(data.profile);
      setProfileDraft(data.profile);
      setEditingPersonalInfo(false);
    } catch (err) {
      setProfileError(
        err.message || 'Beim Speichern ist ein Fehler aufgetreten.'
      );
    } finally {
      setProfileSaving(false);
    }
  }

  // Profil nach der Prüfung bestätigen. Erst dann sind Anschreiben möglich.
  async function confirmProfile() {
    if (!profileId) {
      setProfileError('Das Profil konnte nicht gefunden werden.');
      return;
    }

    setProfileConfirming(true);
    setProfileError('');

    try {
      const res = await apiFetch(`${PROFILE_API_URL}/${profileId}/confirm`, {
        method: 'PATCH',
      });

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, 'Profil konnte nicht bestätigt werden.')
        );
      }

      const data = await res.json();
      setProfileData(data.profile);
      setProfileDraft(data.profile);
    } catch (err) {
      setProfileError(
        err.message || 'Beim Bestätigen ist ein Fehler aufgetreten.'
      );
    } finally {
      setProfileConfirming(false);
    }
  }

  // Anschreiben aus dem bestätigten Profil und der Stellenanzeige erzeugen
  async function generateCoverLetter(e) {
    e.preventDefault();

    setCoverError('');
    setCoverCopied(false);

    if (!profileId || !profileConfirmed) {
      setCoverError('Bitte bestätige zuerst dein CV-Profil.');
      return;
    }

    const jobAdvertisement = coverJobAd.trim();

    if (!jobAdvertisement) {
      setCoverError('Bitte füge die Stellenanzeige ein.');
      return;
    }

    if (jobAdvertisement.length > COVER_LETTER_MAX_JOB_AD_LENGTH) {
      setCoverError(
        `Die Stellenanzeige darf höchstens ${COVER_LETTER_MAX_JOB_AD_LENGTH.toLocaleString('de-DE')} Zeichen lang sein.`
      );
      return;
    }

    setCoverLoading(true);

    try {
      const res = await apiFetch(`${COVER_LETTER_API_URL}/generate`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          cvProfileId: profileId,
          jobAdvertisement,
          language: coverLanguage,
        }),
      });

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, 'Das Anschreiben konnte nicht erstellt werden.')
        );
      }

      const data = await res.json();
      setCoverLetter(data.coverLetter || '');
    } catch (err) {
      setCoverError(
        err.message || 'Beim Erstellen ist ein Fehler aufgetreten.'
      );
    } finally {
      setCoverLoading(false);
    }
  }

  async function copyCoverLetter() {
    try {
      await navigator.clipboard.writeText(coverLetter);
      setCoverCopied(true);
    } catch {
      setCoverError('Kopieren ist in diesem Browser nicht möglich. Markiere den Text bitte von Hand.');
    }
  }

  function openAnalyzer() {
    setActivePage('analyzer');
  }

  // Während der Session-Prüfung Ladeanzeige zeigen
  if (authLoading) {
    return (
      <div className="auth-page">
        <p>CareerAI wird geladen ...</p>
      </div>
    );
  }

  // Ohne Anmeldung keinen Zugriff auf den Arbeitsbereich
  if (!user) {
    return <Auth onAuthSuccess={handleAuthSuccess} />;
  }

  return (
    <div className="app-layout">

      {/* Sidebar */}
      <aside className="sidebar">

        <div className="sidebar-brand">
          <div className="brand-icon">C</div>

          <div>
            <h2>CareerAI</h2>
            <span>Career Assistant</span>
          </div>
        </div>

        <div className="sidebar-section">
          <p className="sidebar-label">HAUPTMENÜ</p>

          <button
            className={`nav-item ${
              activePage === 'dashboard' ? 'active' : ''
            }`}
            onClick={() => setActivePage('dashboard')}
          >
            <span className="nav-icon">▦</span>
            Dashboard
          </button>

          <button
            className={`nav-item ${
              activePage === 'analyzer' ? 'active' : ''
            }`}
            onClick={openAnalyzer}
          >
            <span className="nav-icon">⌕</span>
            CV Analyzer
          </button>

          <button
            className={`nav-item ${
              activePage === 'profile' ? 'active' : ''
            }`}
            onClick={() => setActivePage('profile')}
          >
            <span className="nav-icon">◤</span>
            Mein CV-Profil
          </button>

          <button
            className={`nav-item ${
              activePage === 'cover-letter' ? 'active' : ''
            }`}
            onClick={() => setActivePage('cover-letter')}
          >
            <span className="nav-icon">✉</span>
            Anschreiben
          </button>
        </div>

        <div className="sidebar-section">
          <p className="sidebar-label">WEITERE MODULE</p>

          {modules.filter((module) => !module.available).map((module) => (
            <div className="nav-item disabled" key={module.id}>
              <span className="nav-icon">{module.icon}</span>
              {module.title}
              <span className="nav-soon">Bald</span>
            </div>
          ))}
        </div>

        <div className="sidebar-footer">
          <div className="user-avatar">CV</div>

          <div className="sidebar-user-info">
            <strong>Mein Arbeitsbereich</strong>
            <span>{user?.email || 'Angemeldet'}</span>
          </div>
        </div>

      </aside>

      {/* Main Content */}
      <main className="main-content">

        {/* Top Navigation */}
        <header className="topbar">

          <div>
            <span className="breadcrumb">CareerAI / </span>

            <strong>
              {activePage === 'dashboard' && 'Dashboard'}
              {activePage === 'analyzer' && 'CV Analyzer'}
              {activePage === 'profile' && 'Mein CV-Profil'}
              {activePage === 'cover-letter' && 'Anschreiben'}
            </strong>
          </div>

          <div className="topbar-right">
            <span className="topbar-status">
              <span className="status-dot"></span>
              System bereit
            </span>

            <button
              type="button"
              className="module-link"
              onClick={handleLogout}
              disabled={logoutLoading}
            >
              {logoutLoading ? 'Abmeldung ...' : 'Abmelden'}
            </button>
          </div>

        </header>

        {logoutError && (
          <p className="error">{logoutError}</p>
        )}

        <div className="page-content">

          {/* Dashboard */}
          {activePage === 'dashboard' && (
            <>
              <section className="welcome-section">

                <div>
                  <p className="eyebrow">
                    DEIN KI-KARRIEREASSISTENT
                  </p>

                  <h1>Willkommen bei CareerAI</h1>

                  <p>
                    Alle Werkzeuge für deine nächste berufliche
                    Entwicklung an einem Ort.
                  </p>
                </div>

                <button
                  className="primary-button"
                  onClick={openAnalyzer}
                >
                  Analyse starten <span>→</span>
                </button>

              </section>

              <section className="dashboard-section">

                <div className="section-heading">
                  <div>
                    <h2>Deine Module</h2>
                    <p>
                      Wähle das Werkzeug, mit dem du arbeiten möchtest.
                    </p>
                  </div>
                </div>

                <div className="module-grid">

                  {modules.map((module) => (
                    <article
                      className="module-card"
                      key={module.id}
                    >

                      <div className="module-card-top">

                        <div className="module-icon">
                          {module.icon}
                        </div>

                        <span
                          className={`module-status ${
                            module.available
                              ? 'available'
                              : 'planned'
                          }`}
                        >
                          {module.status}
                        </span>

                      </div>

                      <h3>{module.title}</h3>

                      <p>{module.description}</p>

                      <button
                        className="module-link"
                        disabled={!module.available}
                        onClick={() => setActivePage(module.id)}
                      >
                        {module.available
                          ? 'Modul öffnen →'
                          : 'In Entwicklung'}
                      </button>

                    </article>
                  ))}

                </div>

              </section>

              <section className="info-section">

                <div className="info-icon">i</div>

                <div>
                  <h3>Ein gemeinsamer Karrierebereich</h3>

                  <p>
                    CV-Analyse, Stellenanforderungen, Anschreiben
                    und Interviewvorbereitung werden miteinander
                    verbunden. Die Module werden schrittweise ergänzt.
                  </p>
                </div>

              </section>
            </>
          )}

          {/* CV Analyzer */}
          {activePage === 'analyzer' && (
            <>
              <section className="welcome-section">

                <div>
                  <p className="eyebrow">MODUL 01</p>

                  <h1>CV Analyzer</h1>

                  <p>
                    Vergleiche deinen Lebenslauf mit einer
                    Stellenanzeige und entdecke passende Kompetenzen
                    und mögliche Lücken.
                  </p>
                </div>

              </section>

              <form
                onSubmit={handleSubmit}
                className="card analyzer-form"
              >

                <label className="label">
                  Lebenslauf (PDF)

                  <input
                    type="file"
                    accept="application/pdf"
                    onChange={(e) =>
                      setFile(e.target.files?.[0] || null)
                    }
                    className="file-input"
                  />
                </label>

                {file && (
                  <p className="file-selected">
                    Ausgewählt: {file.name}
                  </p>
                )}

                <label className="label">
                  Stellenanzeige

                  <textarea
                    rows={8}
                    value={jobAd}
                    onChange={(e) => setJobAd(e.target.value)}
                    placeholder="Füge hier den vollständigen Text der Stellenanzeige ein..."
                    className="textarea"
                  />
                </label>

                <button
                  type="submit"
                  disabled={loading}
                  className="primary-button"
                >
                  {loading
                    ? 'Analyse läuft ...'
                    : 'CV jetzt analysieren →'}
                </button>

              </form>

              {error && (
                <p className="error">{error}</p>
              )}

              {result && (
                <section className="results">

                  <div className="score-card">
                    <h2>Matching Score</h2>

                    <div className="score">
                      {result.matchScore}
                      <span>/100</span>
                    </div>

                    <p className="disclaimer">
                      {result.disclaimer}
                    </p>
                  </div>

                  <div className="card">
                    <h3>✓ Passende Kompetenzen</h3>

                    {result.matchingSkills?.length === 0 && (
                      <p>
                        Keine passenden Kompetenzen gefunden.
                      </p>
                    )}

                    <ul>
                      {result.matchingSkills?.map((s, i) => (
                        <li key={i}>
                          <strong>{s.skill}</strong>
                          <span className="evidence">
                            {' — '}{s.evidence}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>

                  <div className="card">
                    <h3>! Mögliche Lücken</h3>

                    {result.gaps?.length === 0 && (
                      <p>Keine Lücken gefunden.</p>
                    )}

                    <ul>
                      {result.gaps?.map((g, i) => (
                        <li key={i}>
                          <strong>{g.requirement}</strong>
                          <span className="evidence">
                            {' — '}{g.reason}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>

                  <div className="card">
                    <h3>Ideen zur Verbesserung</h3>

                    <ul>
                      {result.suggestions?.map((s, i) => (
                        <li key={i}>
                          <strong>{s.title}</strong>
                          <span className="evidence">
                            {' — '}{s.detail}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>

                </section>
              )}
            </>
          )}

          {/* CV Profile */}
          {activePage === 'profile' && (
            <>
              <section className="welcome-section">

                <div>
                  <p className="eyebrow">
                    DEIN PERSÖNLICHES PROFIL
                  </p>

                  <h1>Mein CV-Profil</h1>

                  <p>
                    Extrahiere deine Lebenslaufdaten und verwalte
                    dein persönliches Karriereprofil.
                  </p>
                </div>

              </section>

              <form
                onSubmit={handleProfileUpload}
                className="card analyzer-form"
              >

                <label className="label">
                  Lebenslauf als PDF hochladen

                  <input
                    type="file"
                    accept="application/pdf"
                    onChange={(e) => {
                      setProfileFile(e.target.files?.[0] || null);
                      setProfileData(null);
                      setProfileDraft(null);
                      setEditingPersonalInfo(false);
                      setProfileId(null);
                      setProfileError('');
                    }}
                    className="file-input"
                  />
                </label>

                {profileFile && (
                  <p className="file-selected">
                    Ausgewählt: {profileFile.name}
                  </p>
                )}

                <button
                  type="submit"
                  disabled={profileLoading}
                  className="primary-button"
                >
                  {profileLoading
                    ? 'Lebenslauf wird analysiert ...'
                    : 'CV-Profil extrahieren →'}
                </button>

              </form>

              {profileError && (
                <p className="error">{profileError}</p>
              )}

              {profileData && (
                <section className="results">

                  <div className="card">

                    <h2>Extrahiertes CV-Profil</h2>

                    <p>
                      <strong>Profil-ID:</strong> {profileId}
                    </p>

                    <p>
                      <strong>Status:</strong>{' '}
                      <span
                        className={`module-status ${
                          profileConfirmed ? 'available' : 'planned'
                        }`}
                      >
                        {REVIEW_STATUS_LABELS[profileData.reviewStatus] ||
                          profileData.reviewStatus}
                      </span>
                    </p>

                    <div className="profile-section-heading">
                      <h3>Persönliche Informationen</h3>

                      {!editingPersonalInfo && (
                        <button
                          type="button"
                          className="module-link"
                          onClick={startPersonalInfoEdit}
                        >
                          Bearbeiten
                        </button>
                      )}
                    </div>

                    {editingPersonalInfo ? (
                      <div className="profile-edit-form">

                        <label className="label">
                          Name

                          <input
                            className="textarea"
                            type="text"
                            value={
                              profileDraft?.personalInfo?.fullName || ''
                            }
                            onChange={(e) =>
                              updatePersonalInfo(
                                'fullName',
                                e.target.value
                              )
                            }
                          />

                          {personalInfoErrors.fullName && (
                            <span className="field-error">
                              {personalInfoErrors.fullName}
                            </span>
                          )}
                        </label>

                        <label className="label">
                          E-Mail

                          <input
                            className="textarea"
                            type="email"
                            value={
                              profileDraft?.personalInfo?.email || ''
                            }
                            onChange={(e) =>
                              updatePersonalInfo(
                                'email',
                                e.target.value
                              )
                            }
                          />

                          {personalInfoErrors.email && (
                            <span className="field-error">
                              {personalInfoErrors.email}
                            </span>
                          )}
                        </label>

                        <label className="label">
                          Telefon

                          <input
                            className="textarea"
                            type="tel"
                            value={
                              profileDraft?.personalInfo?.phone || ''
                            }
                            onChange={(e) =>
                              updatePersonalInfo(
                                'phone',
                                e.target.value
                              )
                            }
                          />

                          {personalInfoErrors.phone && (
                            <span className="field-error">
                              {personalInfoErrors.phone}
                            </span>
                          )}
                        </label>

                        <label className="label">
                          Standort

                          <input
                            className="textarea"
                            type="text"
                            value={
                              profileDraft?.personalInfo?.location || ''
                            }
                            onChange={(e) =>
                              updatePersonalInfo(
                                'location',
                                e.target.value
                              )
                            }
                          />

                          {personalInfoErrors.location && (
                            <span className="field-error">
                              {personalInfoErrors.location}
                            </span>
                          )}
                        </label>

                        <div className="profile-edit-actions">

                          <button
                            type="button"
                            className="primary-button"
                            onClick={savePersonalInfo}
                            disabled={
                              profileSaving || hasPersonalInfoErrors
                            }
                          >
                            {profileSaving
                              ? 'Wird gespeichert ...'
                              : 'Speichern'}
                          </button>

                          <button
                            type="button"
                            className="module-link"
                            onClick={cancelPersonalInfoEdit}
                            disabled={profileSaving}
                          >
                            Abbrechen
                          </button>

                        </div>
                      </div>
                    ) : (
                      <>
                        <p>
                          <strong>Name:</strong>{' '}
                          {profileData.personalInfo?.fullName ||
                            'Nicht angegeben'}
                        </p>

                        <p>
                          <strong>E-Mail:</strong>{' '}
                          {profileData.personalInfo?.email ||
                            'Nicht angegeben'}
                        </p>

                        <p>
                          <strong>Telefon:</strong>{' '}
                          {profileData.personalInfo?.phone ||
                            'Nicht angegeben'}
                        </p>

                        <p>
                          <strong>Standort:</strong>{' '}
                          {profileData.personalInfo?.location ||
                            'Nicht angegeben'}
                        </p>
                      </>
                    )}

                    <h3>Berufliches Profil</h3>

                    <p>
                      {profileData.professionalSummary ||
                        'Nicht angegeben'}
                    </p>

                    <h3>Technische Kompetenzen</h3>

                    {profileData.skills?.length > 0 ? (
                      <ul>
                        {profileData.skills.map((skill, index) => (
                          <li key={index}>{skill}</li>
                        ))}
                      </ul>
                    ) : (
                      <p>Keine Kompetenzen extrahiert.</p>
                    )}

                    <h3>Berufserfahrung</h3>

                    {profileData.experiences?.length > 0 ? (
                      profileData.experiences.map(
                        (experience, index) => (
                          <div key={index}>
                            <strong>
                              {experience.position ||
                                'Position nicht angegeben'}
                            </strong>

                            <p>{experience.company}</p>

                            <p>
                              {experience.startDate} –{' '}
                              {experience.endDate || 'Heute'}
                            </p>

                            <ul>
                              {experience.responsibilities?.map(
                                (item, i) => (
                                  <li key={i}>{item}</li>
                                )
                              )}
                            </ul>

                            {experience.technologies?.length > 0 && (
                              <p>
                                <strong>Technologien:</strong>{' '}
                                {experience.technologies.join(', ')}
                              </p>
                            )}
                          </div>
                        )
                      )
                    ) : (
                      <p>Keine Berufserfahrung extrahiert.</p>
                    )}

                    <h3>Ausbildung</h3>

                    {profileData.education?.length > 0 ? (
                      profileData.education.map((item, index) => (
                        <div key={index}>
                          <strong>{item.degree}</strong>
                          <p>{item.institution}</p>
                          <p>{item.fieldOfStudy}</p>
                          <p>
                            {item.startDate} – {item.endDate}
                          </p>
                        </div>
                      ))
                    ) : (
                      <p>Keine Ausbildung extrahiert.</p>
                    )}

                    <h3>Zertifizierungen</h3>

                    {profileData.certifications?.length > 0 ? (
                      <ul>
                        {profileData.certifications.map(
                          (cert, index) => (
                            <li key={index}>
                              <strong>{cert.name}</strong>
                              {' — '}
                              {cert.issuer}
                            </li>
                          )
                        )}
                      </ul>
                    ) : (
                      <p>Keine Zertifizierungen extrahiert.</p>
                    )}

                    <h3>Weiterbildungen</h3>

                    {profileData.trainings?.length > 0 ? (
                      profileData.trainings.map(
                        (training, index) => (
                          <div key={index}>
                            <strong>{training.title}</strong>
                            <p>{training.institution}</p>
                            <p>
                              {training.startDate} –{' '}
                              {training.endDate}
                            </p>

                            {training.topics?.length > 0 && (
                              <p>
                                {training.topics.join(', ')}
                              </p>
                            )}
                          </div>
                        )
                      )
                    ) : (
                      <p>Keine Weiterbildungen extrahiert.</p>
                    )}

                    <h3>Sprachkenntnisse</h3>

                    {profileData.languages?.length > 0 ? (
                      <ul>
                        {profileData.languages.map(
                          (language, index) => (
                            <li key={index}>
                              {language.name} — {language.proficiency}
                            </li>
                          )
                        )}
                      </ul>
                    ) : (
                      <p>Keine Sprachkenntnisse extrahiert.</p>
                    )}

                  </div>

                  {profileConfirmed ? (
                    <div className="info-section confirm-section confirmed">
                      <div className="info-icon">✓</div>

                      <div>
                        <h3>Profil bestätigt</h3>

                        <p>
                          Du hast die Angaben geprüft. Anschreiben werden
                          ausschließlich aus diesem Profil erstellt. Wenn du
                          etwas änderst, musst du das Profil erneut bestätigen.
                        </p>

                        <button
                          type="button"
                          className="primary-button confirm-action"
                          onClick={() => setActivePage('cover-letter')}
                        >
                          Anschreiben erstellen <span>→</span>
                        </button>
                      </div>
                    </div>
                  ) : (
                    <div className="info-section confirm-section">
                      <div className="info-icon">i</div>

                      <div>
                        <h3>Prüfe dein Profil und bestätige es</h3>

                        <p>
                          Die KI hat einen ersten Entwurf erstellt. Prüfe alle
                          Angaben sorgfältig. Anschreiben werden nur aus einem
                          bestätigten Profil erstellt, damit sie keine
                          falschen Angaben über dich enthalten.
                        </p>

                        <button
                          type="button"
                          className="primary-button confirm-action"
                          onClick={confirmProfile}
                          disabled={profileConfirming || editingPersonalInfo}
                        >
                          {profileConfirming
                            ? 'Wird bestätigt ...'
                            : 'Angaben geprüft – Profil bestätigen'}
                        </button>

                        {editingPersonalInfo && (
                          <p className="confirm-hint">
                            Speichere oder verwirf zuerst deine Änderungen.
                          </p>
                        )}
                      </div>
                    </div>
                  )}

                </section>
              )}

            </>
          )}

          {/* Cover Letter */}
          {activePage === 'cover-letter' && (
            <>
              <section className="welcome-section">
                <div>
                  <p className="eyebrow">MODUL 03</p>

                  <h1>Anschreiben</h1>

                  <p>
                    Erstelle ein individuelles Anschreiben aus deinem
                    bestätigten CV-Profil und einer Stellenanzeige.
                  </p>
                </div>
              </section>

              {!profileId && (
                <div className="info-section cover-prerequisite">
                  <div className="info-icon">i</div>

                  <div>
                    <h3>Noch kein CV-Profil</h3>

                    <p>
                      Lade zuerst deinen Lebenslauf hoch, prüfe das
                      extrahierte Profil und bestätige es.
                    </p>

                    <button
                      type="button"
                      className="module-link"
                      onClick={() => setActivePage('profile')}
                    >
                      Zu meinem CV-Profil →
                    </button>
                  </div>
                </div>
              )}

              {profileId && !profileConfirmed && (
                <div className="info-section cover-prerequisite">
                  <div className="info-icon">!</div>

                  <div>
                    <h3>Profil noch nicht bestätigt</h3>

                    <p>
                      Anschreiben werden nur aus einem bestätigten Profil
                      erstellt. Prüfe deine Angaben und bestätige das Profil.
                    </p>

                    <button
                      type="button"
                      className="module-link"
                      onClick={() => setActivePage('profile')}
                    >
                      Profil prüfen und bestätigen →
                    </button>
                  </div>
                </div>
              )}

              {profileId && profileConfirmed && (
                <form
                  onSubmit={generateCoverLetter}
                  className="card analyzer-form"
                >
                  <p className="cover-profile-line">
                    <strong>Profil:</strong>{' '}
                    {profileData?.personalInfo?.fullName || `#${profileId}`}{' '}
                    <span className="module-status available">
                      {REVIEW_STATUS_LABELS.CONFIRMED}
                    </span>
                  </p>

                  <label className="label">
                    Stellenanzeige

                    <textarea
                      rows={10}
                      value={coverJobAd}
                      onChange={(e) => setCoverJobAd(e.target.value)}
                      maxLength={COVER_LETTER_MAX_JOB_AD_LENGTH}
                      placeholder="Füge hier den vollständigen Text der Stellenanzeige ein..."
                      className="textarea"
                    />

                    <span className="char-counter">
                      {coverJobAd.length.toLocaleString('de-DE')} /{' '}
                      {COVER_LETTER_MAX_JOB_AD_LENGTH.toLocaleString('de-DE')} Zeichen
                    </span>
                  </label>

                  <fieldset className="language-choice">
                    <legend>Sprache des Anschreibens</legend>

                    <label>
                      <input
                        type="radio"
                        name="cover-language"
                        value="de"
                        checked={coverLanguage === 'de'}
                        onChange={() => setCoverLanguage('de')}
                      />
                      Deutsch
                    </label>

                    <label>
                      <input
                        type="radio"
                        name="cover-language"
                        value="en"
                        checked={coverLanguage === 'en'}
                        onChange={() => setCoverLanguage('en')}
                      />
                      Englisch
                    </label>
                  </fieldset>

                  <button
                    type="submit"
                    disabled={coverLoading}
                    className="primary-button"
                  >
                    {coverLoading
                      ? 'Anschreiben wird erstellt ...'
                      : 'Anschreiben erstellen →'}
                  </button>
                </form>
              )}

              {coverError && <p className="error">{coverError}</p>}

              {coverLetter && (
                <section className="results">
                  <div className="card">
                    <div className="profile-section-heading">
                      <h2>Dein Anschreiben</h2>

                      <button
                        type="button"
                        className="module-link"
                        onClick={copyCoverLetter}
                      >
                        {coverCopied ? 'Kopiert ✓' : 'Text kopieren'}
                      </button>
                    </div>

                    <textarea
                      className="textarea cover-letter-output"
                      rows={20}
                      value={coverLetter}
                      onChange={(e) => {
                        setCoverLetter(e.target.value);
                        setCoverCopied(false);
                      }}
                      aria-label="Erstelltes Anschreiben"
                    />
                  </div>

                  <div className="info-section">
                    <div className="info-icon">i</div>

                    <div>
                      <h3>Vor dem Versenden prüfen</h3>

                      <p>
                        Der Text ist ein KI-Entwurf auf Basis deines Profils.
                        Lies ihn vollständig, passe ihn an und ergänze
                        Empfänger und Datum selbst.
                      </p>
                    </div>
                  </div>
                </section>
              )}
            </>
          )}

        </div>
      </main>
    </div>
  );
}
