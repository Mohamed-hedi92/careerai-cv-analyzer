
import { useEffect, useState } from 'react';
import './App.css';
import Auth from './Auth';
import { API_BASE_URL, apiFetch, endSession, SESSION_EXPIRED_EVENT } from './api';
import Privacy from './Privacy';
import ProfileEditor from './ProfileEditor';
import RequirementList from './RequirementList';
import { normalizeProfileDraft, validatePersonalInfo } from './profileModel';
import ChangePassword from './ChangePassword';
import FilePicker from './FilePicker';
import JobAdField from './JobAdField';
import ResetPassword from './ResetPassword';
import { clearResetTokenFromUrl, readResetToken } from './resetLink';
import LanguageSwitch from './LanguageSwitch';
import { getLanguage, locale, setLanguage, t } from './i18n';

const API_URL = `${API_BASE_URL}/analysis`;
const PROFILE_API_URL = `${API_BASE_URL}/cv-profiles`;
const AUTH_API_URL = `${API_BASE_URL}/auth`;
const COVER_LETTER_API_URL = `${API_BASE_URL}/cover-letters`;
const REQUIREMENTS_API_URL = `${API_BASE_URL}/job-requirements`;

const modules = [
  {
    id: 'analyzer',
    title: 'CV-Analyse',
    action: 'CV-Analyse öffnen',
    description: 'Lebenslauf mit Stellenanzeigen vergleichen.',
    status: 'Verfügbar',
    available: true,
  },
  {
    id: 'extractor',
    title: 'Anforderungen',
    action: 'Anforderungen öffnen',
    description: 'Pflicht- und optionale Anforderungen aus Stellenanzeigen erkennen.',
    status: 'Verfügbar',
    available: true,
  },
  {
    id: 'cover-letter',
    title: 'Anschreiben',
    action: 'Anschreiben öffnen',
    description: 'Individuelle Anschreiben aus deinem bestätigten Profil erstellen.',
    status: 'Verfügbar',
    available: true,
  },
  {
    id: 'interview',
    title: 'Vorstellungsgespräch',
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
function formatDateTime(value) {
  if (!value) {
    return '';
  }

  const date = new Date(value);

  if (Number.isNaN(date.getTime())) {
    return '';
  }

  return date.toLocaleString(locale(), {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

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

function defaultSubject(language, jobTitle) {
  const title = (jobTitle || '').trim();
  if (language === 'en') {
    return title ? `Application for the position of ${title}` : 'Application';
  }
  return title ? `Bewerbung als ${title}` : 'Bewerbung';
}

/** "12345 Bonn, Deutschland" -> "Bonn": the town for "Bonn, 18.12.2026". */
function placeFromLocation(location) {
  const first = (location || '').split(',')[0].trim();
  return first.replace(/^\d{4,5}\s+/, '');
}

function pdfFileName(company) {
  const slug = (company || '')
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^A-Za-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 60);
  return slug ? `Anschreiben-${slug}.pdf` : 'Anschreiben.pdf';
}

export default function App() {
  const [activePage, setActivePage] = useState('dashboard');
  const [language, setLanguageState] = useState(getLanguage);
  // Opened from a reset link (#reset=…): show the new-password form first.
  const [resetToken, setResetToken] = useState(readResetToken);

  function changeLanguage(next) {
    setLanguage(next);
    setLanguageState(next);
  }

  // Authentifizierung
  const [user, setUser] = useState(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [logoutLoading, setLogoutLoading] = useState(false);
  const [logoutError, setLogoutError] = useState('');
  const [sessionNotice, setSessionNotice] = useState('');
  const [deletePassword, setDeletePassword] = useState('');
  const [deleteConfirmed, setDeleteConfirmed] = useState(false);
  const [deleteLoading, setDeleteLoading] = useState(false);
  const [deleteError, setDeleteError] = useState('');

  // Eine Stellenanzeige für Analyse, Anforderungen und Anschreiben:
  // einmal einfügen, auf allen drei Seiten verwenden.
  const [jobAd, setJobAd] = useState('');

  // CV Analyzer
  const [file, setFile] = useState(null);
  // Mit bestätigtem Profil analysiert die App das Profil; ein PDF ist dann optional.
  const [analyzeWithPdf, setAnalyzeWithPdf] = useState(false);
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  // CV Profile
  const [profileFile, setProfileFile] = useState(null);
  const [fileInputKey, setFileInputKey] = useState(0);
  const [profileData, setProfileData] = useState(null);
  const [profileId, setProfileId] = useState(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const [profileError, setProfileError] = useState('');
  const [profileDraft, setProfileDraft] = useState(null);
  const [editingProfile, setEditingProfile] = useState(false);
  const [profileSaving, setProfileSaving] = useState(false);
  const [profileConfirming, setProfileConfirming] = useState(false);

  // Gespeicherte Profile des Benutzers
  const [profiles, setProfiles] = useState([]);
  const [profilesLoading, setProfilesLoading] = useState(false);
  const [profileOpening, setProfileOpening] = useState(false);
  const [pendingDeleteId, setPendingDeleteId] = useState(null);
  const [deletingProfileId, setDeletingProfileId] = useState(null);

  // Cover Letter
  const [coverLanguage, setCoverLanguage] = useState(getLanguage);
  const [coverLetter, setCoverLetter] = useState('');
  const [coverLoading, setCoverLoading] = useState(false);
  const [coverError, setCoverError] = useState('');
  const [coverCopied, setCoverCopied] = useState(false);
  const [coverWarnings, setCoverWarnings] = useState([]);
  const [coverCorrections, setCoverCorrections] = useState([]);
  const [coverJobTitle, setCoverJobTitle] = useState('');
  const [coverCompany, setCoverCompany] = useState('');
  const [coverSubject, setCoverSubject] = useState('');
  const [coverPlace, setCoverPlace] = useState('');
  const [coverPdfLoading, setCoverPdfLoading] = useState(false);
  const [coverPdfError, setCoverPdfError] = useState('');
  // Erkannte Anforderungen gelten nur für genau den Anzeigentext,
  // aus dem sie stammen (coverRequirementsAd).
  const [coverRequirements, setCoverRequirements] = useState(null);
  const [coverRequirementsAd, setCoverRequirementsAd] = useState('');
  const [coverRequirementsLoading, setCoverRequirementsLoading] = useState(false);

  // Job Requirement Extractor
  const [reqResult, setReqResult] = useState(null);
  const [reqLoading, setReqLoading] = useState(false);
  const [reqError, setReqError] = useState('');

  const profileConfirmed = profileData?.reviewStatus === 'CONFIRMED';

  // Screenreader hören so, dass etwas läuft. Der Button-Text allein wird nicht angesagt.
  const busyMessage =
    (loading && t("Analyse läuft.")) ||
    (profileLoading && t("Lebenslauf wird gelesen.")) ||
    (profileSaving && t("Profil wird gespeichert.")) ||
    (profileConfirming && t("Profil wird bestätigt.")) ||
    ((reqLoading || coverRequirementsLoading) && t("Anforderungen werden erkannt.")) ||
    (coverLoading && t("Anschreiben wird erstellt. Das kann bis zu zwei Minuten dauern.")) ||
    '';

  // Erkannte Anforderungen gelten auf beiden Seiten, solange die Anzeige gleich bleibt.
  const coverRequirementsCurrent =
    Array.isArray(coverRequirements) &&
    coverRequirementsAd === jobAd.trim();

  const analyzeWithProfile = Boolean(profileId && profileConfirmed && !analyzeWithPdf);

  const personalInfoErrors = editingProfile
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

  // Nach Login oder Reload die gespeicherten Profile laden und das
  // neueste öffnen, damit ein bestätigtes Profil nicht „verschwindet“.
  const userEmail = user?.email;

  useEffect(() => {
    if (userEmail) {
      loadProfiles({ openNewest: true });
    }
    // loadProfiles ändert sich bei jedem Render; geladen wird nur bei Benutzerwechsel.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userEmail]);

  // A reset link pasted into a tab where CareerAI is already open changes
  // only the #fragment: the page does not reload, so listen for it.
  useEffect(() => {
    function handleHashChange() {
      const token = readResetToken();
      if (token) {
        setResetToken(token);
      }
    }
    window.addEventListener('hashchange', handleHashChange);
    return () => window.removeEventListener('hashchange', handleHashChange);
  }, []);

  // Abgelaufene Sitzung: zurück zur Anmeldung, mit Hinweis.
  useEffect(() => {
    function handleSessionExpired() {
      resetUserData();
      setUser(null);
      setSessionNotice(t("Deine Sitzung ist abgelaufen. Bitte melde dich erneut an."));
    }

    window.addEventListener(SESSION_EXPIRED_EVENT, handleSessionExpired);
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, handleSessionExpired);
    // resetUserData nutzt nur State-Setter, die sich nie ändern.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Nach erfolgreicher Anmeldung den Benutzer übernehmen
  function handleAuthSuccess(data) {
    setUser(data);
    setSessionNotice('');
    setLogoutError('');
    setError('');
    setActivePage('dashboard');
  }

  // Benutzerbezogene Daten aus dem Frontend zurücksetzen (Abmelden, abgelaufene Sitzung)
  function resetUserData() {
    // Requests still running belong to the old session: cancel them and
    // drop their answers, so none of it reaches the next user.
    endSession();

    setActivePage('dashboard');

    setFile(null);
    setJobAd('');
    setAnalyzeWithPdf(false);
    setResult(null);
    setError('');

    setProfileFile(null);
    setProfileData(null);
    setProfileDraft(null);
    setProfileId(null);
    setProfileError('');
    setEditingProfile(false);
    setProfiles([]);
    setPendingDeleteId(null);

    setCoverLanguage(getLanguage());
    setCoverLetter('');
    setCoverError('');
    setCoverCopied(false);
    setCoverWarnings([]);
    setCoverCorrections([]);
    setCoverRequirements(null);
    setCoverRequirementsAd('');

    setReqResult(null);
    setReqError('');

    // Fields the next user would otherwise inherit (subject line, PDF name)
    setCoverJobTitle('');
    setCoverCompany('');
    setCoverSubject('');
    setCoverPlace('');
    setCoverPdfError('');
    setDeletePassword('');
    setDeleteConfirmed(false);
    setDeleteError('');
    setFileInputKey((key) => key + 1);

    // Dropped requests never reach their finally: reset the busy flags here.
    setLoading(false);
    setProfileLoading(false);
    setProfileSaving(false);
    setProfileConfirming(false);
    setProfilesLoading(false);
    setProfileOpening(false);
    setDeletingProfileId(null);
    setCoverLoading(false);
    setCoverPdfLoading(false);
    setCoverRequirementsLoading(false);
    setReqLoading(false);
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
        throw new Error(t("Abmeldung fehlgeschlagen."));
      }

      setUser(null);
      resetUserData();
    } catch (err) {
      setLogoutError(
        err.message || t("Abmelden hat nicht geklappt. Lade die Seite neu und versuche es noch einmal.")
      );
    } finally {
      setLogoutLoading(false);
    }
  }

  // Konto mit allen Profilen löschen
  async function handleDeleteAccount(e) {
    e.preventDefault();
    setDeleteError('');

    if (!deleteConfirmed || !deletePassword) {
      setDeleteError(t("Bestätige das Löschen und gib dein Passwort ein."));
      return;
    }

    setDeleteLoading(true);

    try {
      const response = await apiFetch(`${API_BASE_URL}/account`, {
        method: 'DELETE',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ password: deletePassword }),
      });

      if (!response.ok) {
        throw new Error(
          await readErrorMessage(response, t("Das Konto konnte nicht gelöscht werden. Versuche es noch einmal."))
        );
      }

      setDeletePassword('');
      setDeleteConfirmed(false);
      setUser(null);
      resetUserData();
      setActivePage('dashboard');
      setSessionNotice(t("Dein Konto und alle Profile wurden gelöscht."));
    } catch (err) {
      setDeleteError(err.message || t("Das Konto konnte nicht gelöscht werden. Versuche es noch einmal."));
    } finally {
      setDeleteLoading(false);
    }
  }

  // CV Analyzer request
  async function handleSubmit(e) {
    e.preventDefault();

    setError('');
    setResult(null);

    if (!analyzeWithProfile && !file) {
      setError(t("Bitte lade deinen Lebenslauf als PDF hoch."));
      return;
    }

    if (!jobAd.trim()) {
      setError(t("Bitte füge die Stellenanzeige ein."));
      return;
    }

    const formData = new FormData();
    if (analyzeWithProfile) {
      formData.append('profileId', profileId);
    } else {
      formData.append('cv', file);
    }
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
          data.error || data.message || t("Die Analyse hat nicht geklappt. Versuche es noch einmal.")
        );
      }

      setResult(data);
    } catch (err) {
      setError(err.message || t("Die Analyse hat nicht geklappt. Die Ursache ist unklar. Versuche es in einer Minute noch einmal."));
    } finally {
      setLoading(false);
    }
  }

  // CV-Profil extrahieren
  async function handleProfileUpload(e) {
    e.preventDefault();

    setProfileError('');

    if (!profileFile) {
      setProfileError(t("Bitte lade deinen Lebenslauf als PDF hoch."));
      return;
    }

    if (profileFile.type !== 'application/pdf') {
      setProfileError(t("Bitte verwende eine PDF-Datei."));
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
            t("CV-Extraktion fehlgeschlagen.")
        );
      }

      setProfileId(data.id);
      setProfileData(data.profile);
      setProfileDraft(data.profile);
      setEditingProfile(false);
      setProfileFile(null);
      setFileInputKey((key) => key + 1);
      setProfiles((current) => [
        {
          id: data.id,
          createdAt: data.createdAt,
          fullName: data.profile?.personalInfo?.fullName ?? null,
          reviewStatus: data.profile?.reviewStatus ?? 'PENDING',
        },
        ...current.filter((item) => item.id !== data.id),
      ]);

      // Ein neues Profil gehört zu einem anderen Lebenslauf.
      setCoverLetter('');
      setCoverError('');
    } catch (err) {
      setProfileError(
        err.message || t("Das Profil konnte nicht aus dem PDF gelesen werden. Versuche es noch einmal.")
      );
    } finally {
      setProfileLoading(false);
    }
  }

  // Liste der eigenen Profile laden. Ist noch kein Profil geöffnet,
  // wird das neueste automatisch geöffnet (z. B. nach Login oder Reload).
  async function loadProfiles({ openNewest = false } = {}) {
    setProfilesLoading(true);

    try {
      const res = await apiFetch(PROFILE_API_URL);

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, t("Deine Profile konnten nicht geladen werden. Lade die Seite neu."))
        );
      }

      const data = await res.json();
      const list = Array.isArray(data) ? data : [];
      setProfiles(list);

      if (openNewest && list.length > 0) {
        await openProfile(list[0].id);
      }
    } catch (err) {
      setProfileError(
        err.message || t("Deine Profile konnten nicht geladen werden. Lade die Seite neu.")
      );
    } finally {
      setProfilesLoading(false);
    }
  }

  // Ein gespeichertes Profil öffnen
  async function openProfile(id) {
    setProfileOpening(true);
    setProfileError('');

    try {
      const res = await apiFetch(`${PROFILE_API_URL}/${id}`);

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, t("Profil konnte nicht geöffnet werden."))
        );
      }

      const data = await res.json();

      setProfileId(data.id);
      setProfileData(data.profile);
      setProfileDraft(data.profile);
      setEditingProfile(false);
      setPendingDeleteId(null);

      // Anschreiben gehört zu einem bestimmten Profil.
      setCoverLetter('');
      setCoverError('');
    } catch (err) {
      setProfileError(
        err.message || t("Profil konnte nicht geöffnet werden.")
      );
    } finally {
      setProfileOpening(false);
    }
  }

  // Profil endgültig löschen (nach Rückfrage in der Liste)
  async function deleteProfile(id) {
    setDeletingProfileId(id);
    setProfileError('');

    try {
      const res = await apiFetch(`${PROFILE_API_URL}/${id}`, {
        method: 'DELETE',
      });

      if (!res.ok && res.status !== 404) {
        throw new Error(
          await readErrorMessage(res, t("Profil konnte nicht gelöscht werden."))
        );
      }

      setProfiles((current) => current.filter((item) => item.id !== id));
      setPendingDeleteId(null);

      if (id === profileId) {
        setProfileId(null);
        setProfileData(null);
        setProfileDraft(null);
        setEditingProfile(false);
        setCoverLetter('');
        setCoverError('');
      }
    } catch (err) {
      setProfileError(
        err.message || t("Löschen hat nicht geklappt. Lade die Seite neu und versuche es noch einmal.")
      );
    } finally {
      setDeletingProfileId(null);
    }
  }

  // Ganzes Profil bearbeiten
  function startProfileEdit() {
    setProfileDraft(structuredClone(profileData));
    setEditingProfile(true);
    setProfileError('');
  }

  function cancelProfileEdit() {
    setProfileDraft(profileData);
    setEditingProfile(false);
    setProfileError('');
  }

  // Profil speichern. Das Backend setzt den Status danach auf PENDING.
  async function saveProfile() {
    if (!profileId || !profileDraft) {
      setProfileError(t("Das Profil konnte nicht gefunden werden."));
      return;
    }

    const errors = validatePersonalInfo(profileDraft.personalInfo || {});

    if (Object.keys(errors).length > 0) {
      setProfileError(t("Bitte korrigiere zuerst die markierten Eingaben."));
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
        body: JSON.stringify(normalizeProfileDraft(profileDraft)),
      });

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, t("Profil konnte nicht gespeichert werden."))
        );
      }

      const data = await res.json();

      setProfileData(data.profile);
      setProfileDraft(data.profile);
      setEditingProfile(false);
      updateProfileSummary(profileId, data.profile);
    } catch (err) {
      setProfileError(
        err.message || t("Speichern hat nicht geklappt. Versuche es noch einmal.")
      );
    } finally {
      setProfileSaving(false);
    }
  }

  // Name und Status in der Profilliste aktuell halten
  function updateProfileSummary(id, profile) {
    setProfiles((current) =>
      current.map((item) =>
        item.id === id
          ? {
              ...item,
              fullName: profile?.personalInfo?.fullName ?? item.fullName,
              reviewStatus: profile?.reviewStatus ?? item.reviewStatus,
            }
          : item
      )
    );
  }

  // Anforderungen einer Stellenanzeige erkennen lassen
  async function requestRequirements(jobAdvertisement) {
    const res = await apiFetch(`${REQUIREMENTS_API_URL}/extract`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ jobAdvertisement }),
    });

    if (!res.ok) {
      throw new Error(
        await readErrorMessage(res, t("Anforderungen konnten nicht erkannt werden."))
      );
    }

    return res.json();
  }

  async function handleExtractRequirements(e) {
    e.preventDefault();

    setReqError('');
    setReqResult(null);

    const jobAdvertisement = jobAd.trim();

    if (!jobAdvertisement) {
      setReqError(t("Bitte füge die Stellenanzeige ein."));
      return;
    }

    setReqLoading(true);

    try {
      storeRequirements(await requestRequirements(jobAdvertisement), jobAdvertisement);
    } catch (err) {
      setReqError(err.message || t("Die Anforderungen konnten nicht erkannt werden. Versuche es noch einmal."));
    } finally {
      setReqLoading(false);
    }
  }

  // Erkannte Anforderungen für beide Seiten merken (Anforderungen und Anschreiben),
  // damit dieselbe Anzeige nur einmal an die KI geht.
  function storeRequirements(data, jobAdvertisement) {
    setReqResult(data);
    setCoverRequirements(data.requirements || []);
    setCoverJobTitle(data.jobTitle || '');
    setCoverCompany(data.company || '');
    setCoverRequirementsAd(jobAdvertisement);
  }

  // Auf der Anschreiben-Seite: Anforderungen der eingefügten Anzeige erkennen
  async function detectCoverRequirements() {
    const jobAdvertisement = jobAd.trim();

    setCoverError('');

    if (!jobAdvertisement) {
      setCoverError(t("Bitte füge zuerst die Stellenanzeige ein."));
      return;
    }

    setCoverRequirementsLoading(true);

    try {
      storeRequirements(await requestRequirements(jobAdvertisement), jobAdvertisement);
    } catch (err) {
      setCoverError(err.message || t("Die Anforderungen konnten nicht erkannt werden. Versuche es noch einmal."));
    } finally {
      setCoverRequirementsLoading(false);
    }
  }

  // Profil nach der Prüfung bestätigen. Erst dann sind Anschreiben möglich.
  async function confirmProfile() {
    if (!profileId) {
      setProfileError(t("Das Profil konnte nicht gefunden werden."));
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
          await readErrorMessage(res, t("Profil konnte nicht bestätigt werden."))
        );
      }

      const data = await res.json();
      setProfileData(data.profile);
      setProfileDraft(data.profile);
      updateProfileSummary(profileId, data.profile);
    } catch (err) {
      setProfileError(
        err.message || t("Bestätigen hat nicht geklappt. Versuche es noch einmal.")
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
    setCoverWarnings([]);
    setCoverCorrections([]);

    if (!profileId || !profileConfirmed) {
      setCoverError(t("Bitte bestätige zuerst dein CV-Profil."));
      return;
    }

    const jobAdvertisement = jobAd.trim();

    if (!jobAdvertisement) {
      setCoverError(t("Bitte füge die Stellenanzeige ein."));
      return;
    }

    if (jobAdvertisement.length > COVER_LETTER_MAX_JOB_AD_LENGTH) {
      setCoverError(
        t('Die Stellenanzeige darf höchstens {max} Zeichen lang sein.', {
          max: COVER_LETTER_MAX_JOB_AD_LENGTH.toLocaleString(locale()),
        })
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
          requirements: coverRequirementsCurrent ? coverRequirements : null,
        }),
      });

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, t("Das Anschreiben konnte nicht erstellt werden."))
        );
      }

      const data = await res.json();
      setCoverLetter(data.coverLetter || '');
      setCoverWarnings(Array.isArray(data.warnings) ? data.warnings : []);
      setCoverCorrections(Array.isArray(data.corrections) ? data.corrections : []);
      setCoverPdfError('');
      setCoverSubject(defaultSubject(coverLanguage, coverJobTitle));
      setCoverPlace(placeFromLocation(profileData?.personalInfo?.location));
    } catch (err) {
      setCoverError(
        err.message || t("Das Anschreiben konnte nicht erstellt werden. Die Ursache ist unklar. Versuche es in einer Minute noch einmal.")
      );
    } finally {
      setCoverLoading(false);
    }
  }

  async function downloadCoverLetterPdf() {
    setCoverPdfError('');
    setCoverPdfLoading(true);

    try {
      const res = await apiFetch(`${COVER_LETTER_API_URL}/pdf`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          cvProfileId: profileId,
          letter: coverLetter,
          subject: coverSubject.trim(),
          place: coverPlace.trim(),
          language: coverLanguage,
        }),
      });

      if (!res.ok) {
        throw new Error(
          await readErrorMessage(res, t("Das PDF konnte nicht erstellt werden. Versuche es noch einmal."))
        );
      }

      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = pdfFileName(coverCompany);
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setCoverPdfError(err.message || t("Das PDF konnte nicht erstellt werden. Versuche es noch einmal."));
    } finally {
      setCoverPdfLoading(false);
    }
  }

  async function copyCoverLetter() {
    try {
      await navigator.clipboard.writeText(coverLetter);
      setCoverCopied(true);
    } catch {
      setCoverError(t("Kopieren ist in diesem Browser nicht möglich. Markiere den Text bitte von Hand."));
    }
  }

  function openAnalyzer() {
    setActivePage('analyzer');
  }

  // Während der Session-Prüfung Ladeanzeige zeigen
  if (resetToken) {
    return (
      <ResetPassword
        token={resetToken}
        language={language}
        onLanguageChange={changeLanguage}
        onDone={(message) => {
          clearResetTokenFromUrl();
          setResetToken(null);
          setSessionNotice(message);
        }}
      />
    );
  }

  if (authLoading) {
    return (
      <div className="auth-page">
        <p>{t("CareerAI wird geladen ...")}</p>
      </div>
    );
  }

  // Ohne Anmeldung keinen Zugriff auf den Arbeitsbereich
  if (!user) {
    return (
      <Auth
        onAuthSuccess={handleAuthSuccess}
        notice={sessionNotice}
        language={language}
        onLanguageChange={changeLanguage}
      />
    );
  }

  return (
    <div className="app-layout">

      {/* Sidebar */}
      <aside className="sidebar">

        <div className="sidebar-brand">
          <div className="brand-icon">C</div>

          <div>
            <h2>CareerAI</h2>
            <span>{t("Karriere-Assistent")}</span>
          </div>
        </div>

        <div className="sidebar-section">
          <p className="sidebar-label">{t("Hauptmenü")}</p>

          <button
            className={`nav-item ${
              activePage === 'dashboard' ? 'active' : ''
            }`}
          aria-current={activePage === 'dashboard' ? 'page' : undefined}
            onClick={() => setActivePage('dashboard')}
          >
            Dashboard
          </button>

          <button
            className={`nav-item ${
              activePage === 'analyzer' ? 'active' : ''
            }`}
          aria-current={activePage === 'analyzer' ? 'page' : undefined}
            onClick={openAnalyzer}
          >
            {t("CV-Analyse")}
          </button>

          <button
            className={`nav-item ${
              activePage === 'profile' ? 'active' : ''
            }`}
          aria-current={activePage === 'profile' ? 'page' : undefined}
            onClick={() => setActivePage('profile')}
          >
            {t("Mein CV-Profil")}
          </button>

          <button
            className={`nav-item ${
              activePage === 'extractor' ? 'active' : ''
            }`}
          aria-current={activePage === 'extractor' ? 'page' : undefined}
            onClick={() => setActivePage('extractor')}
          >
            {t("Anforderungen")}
          </button>

          <button
            className={`nav-item ${
              activePage === 'cover-letter' ? 'active' : ''
            }`}
          aria-current={activePage === 'cover-letter' ? 'page' : undefined}
            onClick={() => setActivePage('cover-letter')}
          >
            {t("Anschreiben")}
          </button>
        </div>

        <div className="sidebar-section">
          <p className="sidebar-label">{t("Weitere Module")}</p>

          {modules.filter((module) => !module.available).map((module) => (
            <div className="nav-item disabled" key={module.id}>
              {t(module.title)}
              <span className="nav-soon">{t("Bald")}</span>
            </div>
          ))}
        </div>

        <div className="sidebar-footer">
          <div className="user-avatar">CV</div>

          <div className="sidebar-user-info">
            <strong>{t("Mein Arbeitsbereich")}</strong>
            <span>{user?.email || t("Angemeldet")}</span>
          </div>
        </div>

      </aside>

      {/* Main Content */}
      <main className="main-content">

        {/* Top Navigation */}
        <header className="topbar">

          <div>
            <span className="breadcrumb">{t("CareerAI /")}{' '}</span>

            <strong>
              {activePage === 'dashboard' && 'Dashboard'}
              {activePage === 'analyzer' && t("CV-Analyse")}
              {activePage === 'profile' && t("Mein CV-Profil")}
              {activePage === 'extractor' && t("Anforderungen")}
              {activePage === 'cover-letter' && t("Anschreiben")}
              {activePage === 'account' && t("Konto")}
            </strong>
          </div>

          <div className="topbar-right">
            <LanguageSwitch language={language} onChange={changeLanguage} />

            <button
              type="button"
              className="text-button"
              onClick={() => setActivePage('account')}
              aria-current={activePage === 'account' ? 'page' : undefined}
            >
              {t("Konto")}
            </button>

            <button
              type="button"
              className="module-link"
              onClick={handleLogout}
              disabled={logoutLoading}
            >
              {logoutLoading ? t("Abmeldung ...") : t("Abmelden")}
            </button>
          </div>

        </header>

        {logoutError && (
          <p className="error" role="alert">{logoutError}</p>
        )}

        <p className="visually-hidden" role="status">{busyMessage}</p>

        <div className="page-content">

          {/* Dashboard */}
          {activePage === 'dashboard' && (
            <>
              <section className="welcome-section">

                <div>

                  <h1>{t("Willkommen bei CareerAI")}</h1>

                  <p>
                    {t("Lebenslauf prüfen, Anforderungen einer Stelle erkennen und ein Anschreiben aus deinem bestätigten Profil erstellen.")}
                  </p>
                </div>

                <button
                  className="primary-button"
                  onClick={openAnalyzer}
                >
                  {t("Zur CV-Analyse")}
                </button>

              </section>

              <section className="dashboard-section">

                <div className="section-heading">
                  <div>
                    <h2>{t("Deine Module")}</h2>
                  </div>
                </div>

                <div className="module-grid">

                  {modules.map((module) => (
                    <article
                      className="module-card"
                      key={module.id}
                    >

                      <div className="module-card-top">

                        <span
                          className={`module-status ${
                            module.available
                              ? 'available'
                              : 'planned'
                          }`}
                        >
                          {t(module.status)}
                        </span>

                      </div>

                      <h3>{t(module.title)}</h3>

                      <p>{t(module.description)}</p>

                      <button
                        className="module-link"
                        disabled={!module.available}
                        onClick={() => setActivePage(module.id)}
                      >
                        {module.available
                          ? t(module.action)
                          : t("In Entwicklung")}
                      </button>

                    </article>
                  ))}

                </div>

              </section>

              <section className="info-section">

                <div className="info-icon">i</div>

                <div>
                  <h3>{t("So gehst du vor")}</h3>

                  <ol className="info-steps">
                    <li>{t("Lebenslauf hochladen und Profil bestätigen.")}</li>
                    <li>{t("Anforderungen der Stelle erkennen.")}</li>
                    <li>{t("Anschreiben erstellen und prüfen.")}</li>
                  </ol>
                </div>

              </section>
            </>
          )}

          {/* CV Analyzer */}
          {activePage === 'analyzer' && (
            <>
              <section className="welcome-section">

                <div>

                  <h1>{t("CV-Analyse")}</h1>

                  <p>
                    {t("Vergleiche deinen Lebenslauf mit einer Stellenanzeige und entdecke passende Kompetenzen und mögliche Lücken.")}
                  </p>
                </div>

              </section>

              <form
                onSubmit={handleSubmit}
                className="card analyzer-form"
              >

                {analyzeWithProfile ? (
                  <p className="cover-profile-line">
                    <strong>{t("Profil:")}</strong>{' '}
                    {profileData?.personalInfo?.fullName || `#${profileId}`}{' '}
                    <span className="module-status available">
                      {t(REVIEW_STATUS_LABELS.CONFIRMED)}
                    </span>{' '}
                    <button
                      type="button"
                      className="text-button"
                      onClick={() => setAnalyzeWithPdf(true)}
                    >
                      {t("Stattdessen ein PDF hochladen")}
                    </button>
                  </p>
                ) : (
                  <>
                    <FilePicker
                      label={t("Lebenslauf (PDF)")}
                      accept="application/pdf"
                      file={file}
                      onChange={(selected) => {
                        setFile(selected);
                        // Auf "Mein CV-Profil" ist dieselbe Datei schon ausgewählt.
                        if (!profileFile) setProfileFile(selected);
                      }}
                    />

                    {profileId && profileConfirmed ? (
                      <p className="editor-hint">
                        <button
                          type="button"
                          className="text-button"
                          onClick={() => setAnalyzeWithPdf(false)}
                        >
                          {t("Doch mein bestätigtes CV-Profil verwenden")}
                        </button>
                      </p>
                    ) : (
                      <p className="editor-hint">
                        {t("Mit einem bestätigten CV-Profil musst du kein PDF mehr hochladen.")}{' '}
                        <button
                          type="button"
                          className="text-button"
                          onClick={() => setActivePage('profile')}
                        >
                          {t("Zum CV-Profil")}
                        </button>
                      </p>
                    )}
                  </>
                )}

                <JobAdField
                  value={jobAd}
                  onChange={setJobAd}
                  maxLength={COVER_LETTER_MAX_JOB_AD_LENGTH}
                  rows={8}
                />

                <button
                  type="submit"
                  disabled={loading}
                  className="primary-button"
                >
                  {loading
                    ? t("Analyse läuft ...")
                    : t("CV analysieren")}
                </button>

              </form>

              {error && (
                <p className="error" role="alert">{error}</p>
              )}

              {result && (
                <section className="results">

                  <div className="score-card">
                    <h2>{t("Übereinstimmung")}</h2>

                    <div className="score">
                      {result.matchScore}
                      <span>/100</span>
                    </div>

                    <p className="disclaimer">
                      {result.disclaimer}
                    </p>
                  </div>

                  <div className="card">
                    <h3>{t("Passende Kompetenzen")}</h3>

                    {result.matchingSkills?.length === 0 && (
                      <p>
                        {t("Keine passenden Kompetenzen gefunden.")}
                      </p>
                    )}

                    <ul>
                      {result.matchingSkills?.map((s, i) => (
                        <li key={i}>
                          <strong>{s.skill}</strong>
                          <span className="evidence">
                            {': '}{s.evidence}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>

                  <div className="card">
                    <h3>{t("Mögliche Lücken")}</h3>

                    {result.gaps?.length === 0 && (
                      <p>{t("Keine Lücken gefunden.")}</p>
                    )}

                    <ul>
                      {result.gaps?.map((g, i) => (
                        <li key={i}>
                          <strong>{g.requirement}</strong>
                          <span className="evidence">
                            {': '}{g.reason}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>

                  <div className="card">
                    <h3>{t("Ideen zur Verbesserung")}</h3>

                    <ul>
                      {result.suggestions?.map((s, i) => (
                        <li key={i}>
                          <strong>{s.title}</strong>
                          <span className="evidence">
                            {': '}{s.detail}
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

                  <h1>{t("Mein CV-Profil")}</h1>

                  <p>
                    {t("Extrahiere deine Lebenslaufdaten und verwalte dein persönliches Karriereprofil.")}
                  </p>
                </div>

              </section>

              {profiles.length > 0 && (
                <section className="card profile-list-card">
                  <div className="profile-section-heading">
                    <h2>{t("Meine Profile")}</h2>

                    {(profilesLoading || profileOpening) && (
                      <span className="profile-list-meta">{t("Wird geladen ...")}</span>
                    )}
                  </div>

                  <ul className="profile-list">
                    {profiles.map((item) => {
                      const isOpen = item.id === profileId;
                      const askDelete = pendingDeleteId === item.id;
                      const deleting = deletingProfileId === item.id;

                      return (
                        <li
                          key={item.id}
                          className={`profile-list-item ${isOpen ? 'open' : ''}`}
                        >
                          <div className="profile-list-main">
                            <strong>{item.fullName || t("Ohne Namen")}</strong>

                            <span className="profile-list-meta">
                              {formatDateTime(item.createdAt)}{t(", Profil #")}{item.id}
                            </span>
                          </div>

                          <span
                            className={`module-status ${
                              item.reviewStatus === 'CONFIRMED'
                                ? 'available'
                                : 'planned'
                            }`}
                          >
                            {t(REVIEW_STATUS_LABELS[item.reviewStatus]) ||
                              t("Unbekannt")}
                          </span>

                          <div className="profile-list-actions">
                            {askDelete ? (
                              <>
                                <span className="profile-list-question">
                                  {t("Endgültig löschen?")}
                                </span>

                                <button
                                  type="button"
                                  className="text-button danger"
                                  onClick={() => deleteProfile(item.id)}
                                  disabled={deleting}
                                >
                                  {deleting ? t("Wird gelöscht ...") : t("Ja, löschen")}
                                </button>

                                <button
                                  type="button"
                                  className="text-button"
                                  onClick={() => setPendingDeleteId(null)}
                                  disabled={deleting}
                                >
                                  {t("Abbrechen")}
                                </button>
                              </>
                            ) : (
                              <>
                                {isOpen ? (
                                  <span className="profile-list-open">
                                    {t("Geöffnet")}
                                  </span>
                                ) : (
                                  <button
                                    type="button"
                                    className="text-button"
                                    onClick={() => openProfile(item.id)}
                                    disabled={profileOpening || editingProfile}
                                  >
                                    {t("Öffnen")}
                                  </button>
                                )}

                                <button
                                  type="button"
                                  className="text-button danger"
                                  onClick={() => setPendingDeleteId(item.id)}
                                  disabled={editingProfile}
                                >
                                  {t("Löschen")}
                                </button>
                              </>
                            )}
                          </div>
                        </li>
                      );
                    })}
                  </ul>
                </section>
              )}

              <form
                onSubmit={handleProfileUpload}
                className="card analyzer-form"
              >

                <FilePicker
                  label={
                    profiles.length > 0
                      ? t("Neuen Lebenslauf als PDF hochladen")
                      : t("Lebenslauf als PDF hochladen")
                  }
                  accept="application/pdf"
                  file={profileFile}
                  inputKey={fileInputKey}
                  onChange={(selected) => {
                    setProfileFile(selected);
                    setProfileError('');
                  }}
                />

                <button
                  type="submit"
                  disabled={profileLoading}
                  className="primary-button"
                >
                  {profileLoading
                    ? t("Lebenslauf wird analysiert ...")
                    : t("CV-Profil extrahieren")}
                </button>

              </form>

              {profileError && (
                <p className="error" role="alert">{profileError}</p>
              )}

              {profileData && (
                <section className="results">

                  <div className="card">

                    <div className="profile-section-heading profile-card-heading">
                      <h2>
                        {editingProfile
                          ? t("CV-Profil bearbeiten")
                          : t("Extrahiertes CV-Profil")}
                      </h2>

                      {!editingProfile && (
                        <button
                          type="button"
                          className="module-link"
                          onClick={startProfileEdit}
                        >
                          {t("Profil bearbeiten")}
                        </button>
                      )}
                    </div>

                    <p>
                      <strong>{t("Status:")}</strong>{' '}
                      <span
                        className={`module-status ${
                          profileConfirmed ? 'available' : 'planned'
                        }`}
                      >
                        {t(REVIEW_STATUS_LABELS[profileData.reviewStatus]) ||
                          profileData.reviewStatus}
                      </span>
                    </p>

                    {editingProfile ? (
                      <>
                        <p className="editor-hint">
                          {t("Korrigiere oder ergänze alle Angaben, die die KI aus deinem Lebenslauf übernommen hat. Entferne alles, was nicht stimmt. Nach dem Speichern musst du das Profil erneut bestätigen.")}
                        </p>

                        <ProfileEditor
                          draft={profileDraft}
                          errors={personalInfoErrors}
                          onChange={setProfileDraft}
                        />

                        <div className="profile-edit-actions editor-actions">
                          <button
                            type="button"
                            className="primary-button"
                            onClick={saveProfile}
                            disabled={profileSaving || hasPersonalInfoErrors}
                          >
                            {profileSaving
                              ? t("Wird gespeichert ...")
                              : t("Profil speichern")}
                          </button>

                          <button
                            type="button"
                            className="module-link"
                            onClick={cancelProfileEdit}
                            disabled={profileSaving}
                          >
                            {t("Abbrechen")}
                          </button>
                        </div>
                      </>
                    ) : (
                      <>
                        <h3>{t("Persönliche Informationen")}</h3>

                        <p>
                          <strong>{t("Name:")}</strong>{' '}
                          {profileData.personalInfo?.fullName ||
                            t("Nicht angegeben")}
                        </p>

                        <p>
                          <strong>{t("E-Mail:")}</strong>{' '}
                          {profileData.personalInfo?.email ||
                            t("Nicht angegeben")}
                        </p>

                        <p>
                          <strong>{t("Telefon:")}</strong>{' '}
                          {profileData.personalInfo?.phone ||
                            t("Nicht angegeben")}
                        </p>

                        <p>
                          <strong>{t("Standort:")}</strong>{' '}
                          {profileData.personalInfo?.location ||
                            t("Nicht angegeben")}
                        </p>

                    <h3>{t("Berufliches Profil")}</h3>

                    <p>
                      {profileData.professionalSummary ||
                        t("Nicht angegeben")}
                    </p>

                    <h3>{t("Technische Kompetenzen")}</h3>

                    {profileData.skills?.length > 0 ? (
                      <ul>
                        {profileData.skills.map((skill, index) => (
                          <li key={index}>{skill}</li>
                        ))}
                      </ul>
                    ) : (
                      <p>{t("Keine Kompetenzen extrahiert.")}</p>
                    )}

                    <h3>{t("Berufserfahrung")}</h3>

                    {profileData.experiences?.length > 0 ? (
                      profileData.experiences.map(
                        (experience, index) => (
                          <div key={index}>
                            <strong>
                              {experience.position ||
                                t("Position nicht angegeben")}
                            </strong>

                            <p>{experience.company}</p>

                            <p>
                              {experience.startDate} –{' '}
                              {experience.endDate || t("Heute")}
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
                                <strong>{t("Technologien:")}</strong>{' '}
                                {experience.technologies.join(', ')}
                              </p>
                            )}
                          </div>
                        )
                      )
                    ) : (
                      <p>{t("Keine Berufserfahrung extrahiert.")}</p>
                    )}

                    <h3>{t("Ausbildung")}</h3>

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
                      <p>{t("Keine Ausbildung extrahiert.")}</p>
                    )}

                    <h3>{t("Zertifizierungen")}</h3>

                    {profileData.certifications?.length > 0 ? (
                      <ul>
                        {profileData.certifications.map(
                          (cert, index) => (
                            <li key={index}>
                              <strong>{cert.name}</strong>
                              {': '}
                              {cert.issuer}
                            </li>
                          )
                        )}
                      </ul>
                    ) : (
                      <p>{t("Keine Zertifizierungen extrahiert.")}</p>
                    )}

                    <h3>{t("Weiterbildungen")}</h3>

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
                      <p>{t("Keine Weiterbildungen extrahiert.")}</p>
                    )}

                    <h3>{t("Sprachkenntnisse")}</h3>

                    {profileData.languages?.length > 0 ? (
                      <ul>
                        {profileData.languages.map(
                          (language, index) => (
                            <li key={index}>
                              {language.name}: {language.proficiency}
                            </li>
                          )
                        )}
                      </ul>
                    ) : (
                      <p>{t("Keine Sprachkenntnisse extrahiert.")}</p>
                    )}
                      </>
                    )}

                  </div>

                  {profileConfirmed ? (
                    <div className="info-section confirm-section confirmed">
                      <div className="info-icon">✓</div>

                      <div>
                        <h3>{t("Profil bestätigt")}</h3>

                        <p>
                          {t("Du hast die Angaben geprüft. Anschreiben werden ausschließlich aus diesem Profil erstellt. Wenn du etwas änderst, musst du das Profil erneut bestätigen.")}
                        </p>

                        <button
                          type="button"
                          className="primary-button confirm-action"
                          onClick={() => setActivePage('cover-letter')}
                        >
                          {t("Anschreiben erstellen")}
                        </button>
                      </div>
                    </div>
                  ) : (
                    <div className="info-section confirm-section">
                      <div className="info-icon">i</div>

                      <div>
                        <h3>{t("Prüfe dein Profil und bestätige es")}</h3>

                        <p>
                          {t("Die KI hat einen ersten Entwurf erstellt. Prüfe alle Angaben sorgfältig. Anschreiben werden nur aus einem bestätigten Profil erstellt, damit sie keine falschen Angaben über dich enthalten.")}
                        </p>

                        <button
                          type="button"
                          className="primary-button confirm-action"
                          onClick={confirmProfile}
                          disabled={profileConfirming || editingProfile}
                        >
                          {profileConfirming
                            ? t("Wird bestätigt ...")
                            : t("Profil bestätigen")}
                        </button>

                        {editingProfile && (
                          <p className="confirm-hint">
                            {t("Speichere oder verwirf zuerst deine Änderungen.")}
                          </p>
                        )}
                      </div>
                    </div>
                  )}

                </section>
              )}

            </>
          )}

          {/* Job Requirement Extractor */}
          {activePage === 'extractor' && (
            <>
              <section className="welcome-section">
                <div>

                  <h1>{t("Anforderungen")}</h1>

                  <p>
                    {t("Erkenne Pflicht- und optionale Anforderungen einer Stellenanzeige. Jede Anforderung ist mit einem Zitat aus der Anzeige belegt.")}
                  </p>
                </div>
              </section>

              <form
                onSubmit={handleExtractRequirements}
                className="card analyzer-form"
              >
                <JobAdField
                  value={jobAd}
                  onChange={setJobAd}
                  maxLength={COVER_LETTER_MAX_JOB_AD_LENGTH}
                />

                <button
                  type="submit"
                  disabled={reqLoading}
                  className="primary-button"
                >
                  {reqLoading
                    ? t("Anforderungen werden erkannt ...")
                    : t("Anforderungen erkennen")}
                </button>
              </form>

              {reqError && <p className="error" role="alert">{reqError}</p>}

              {reqResult && coverRequirementsCurrent && (
                <section className="results">
                  <div className="card">
                    <div className="profile-section-heading">
                      <h2>
                        {reqResult.jobTitle || t("Erkannte Anforderungen")}
                        {reqResult.company && (
                          <span className="requirement-company">
                            {', '}{reqResult.company}
                          </span>
                        )}
                      </h2>

                      {profileConfirmed && (
                        <button
                          type="button"
                          className="module-link"
                          onClick={() => setActivePage('cover-letter')}
                        >
                          {t("Anschreiben erstellen")}
                        </button>
                      )}
                    </div>

                    <RequirementList requirements={reqResult.requirements} />

                    {reqResult.discardedWithoutEvidence > 0 && (
                      <p className="requirement-discarded">
                        {reqResult.discardedWithoutEvidence === 1
                          ? t('1 Anforderung wurde verworfen, weil ihr Zitat nicht in der Anzeige vorkommt.')
                          : t('{count} Anforderungen wurden verworfen, weil ihr Zitat nicht in der Anzeige vorkommt.', {
                              count: reqResult.discardedWithoutEvidence,
                            })}
                      </p>
                    )}

                    {!profileConfirmed && (
                      <p className="requirement-discarded">
                        {t("Für ein Anschreiben mit diesen Anforderungen bestätige zuerst dein CV-Profil.")}{' '}
                        <button
                          type="button"
                          className="text-button"
                          onClick={() => setActivePage('profile')}
                        >
                          {t("Zum CV-Profil")}
                        </button>
                      </p>
                    )}
                  </div>
                </section>
              )}
            </>
          )}

          {/* Cover Letter */}
          {activePage === 'account' && (
            <>
              <section className="welcome-section">
                <div>
                  <h1>{t("Konto")}</h1>
                  <p>{t("Angemeldet als")}{' '}{user?.email}.</p>
                </div>
              </section>

              <ChangePassword />

              <form className="card analyzer-form" onSubmit={handleDeleteAccount}>
                <h2>{t("Konto löschen")}</h2>
                <p className="editor-hint">
                  {t("Löscht dein Konto und alle gespeicherten CV-Profile endgültig. Das lässt sich nicht rückgängig machen.")}
                </p>

                <label className="language-choice">
                  <input
                    type="checkbox"
                    checked={deleteConfirmed}
                    onChange={(e) => setDeleteConfirmed(e.target.checked)}
                  />
                  {t("Ich möchte mein Konto und alle Profile löschen.")}
                </label>

                <label className="label" htmlFor="delete-password">
                  {t("Passwort zur Bestätigung")}
                  <input
                    id="delete-password"
                    className="text-input"
                    type="password"
                    autoComplete="current-password"
                    value={deletePassword}
                    onChange={(e) => setDeletePassword(e.target.value)}
                    maxLength={200}
                  />
                </label>

                {deleteError && <p className="error" role="alert">{deleteError}</p>}

                <button
                  type="submit"
                  className="primary-button danger-button"
                  disabled={deleteLoading || !deleteConfirmed || !deletePassword}
                >
                  {deleteLoading ? t("Konto wird gelöscht …") : t("Konto endgültig löschen")}
                </button>
              </form>

              <section className="card analyzer-form">
                <Privacy />
              </section>
            </>
          )}

          {activePage === 'cover-letter' && (
            <>
              <section className="welcome-section">
                <div>

                  <h1>{t("Anschreiben")}</h1>

                  <p>
                    {t("Erstelle ein individuelles Anschreiben aus deinem bestätigten CV-Profil und einer Stellenanzeige.")}
                  </p>
                </div>
              </section>

              {!profileId && (
                <div className="info-section cover-prerequisite">
                  <div className="info-icon">i</div>

                  <div>
                    <h3>{t("Noch kein CV-Profil")}</h3>

                    <p>
                      {t("Lade zuerst deinen Lebenslauf hoch, prüfe das extrahierte Profil und bestätige es.")}
                    </p>

                    <button
                      type="button"
                      className="module-link"
                      onClick={() => setActivePage('profile')}
                    >
                      {t("Zu meinem CV-Profil")}
                    </button>
                  </div>
                </div>
              )}

              {profileId && !profileConfirmed && (
                <div className="info-section cover-prerequisite">
                  <div className="info-icon">!</div>

                  <div>
                    <h3>{t("Profil noch nicht bestätigt")}</h3>

                    <p>
                      {t("Anschreiben werden nur aus einem bestätigten Profil erstellt. Prüfe deine Angaben und bestätige das Profil.")}
                    </p>

                    <button
                      type="button"
                      className="module-link"
                      onClick={() => setActivePage('profile')}
                    >
                      {t("Profil prüfen und bestätigen")}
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
                    <strong>{t("Profil:")}</strong>{' '}
                    {profileData?.personalInfo?.fullName || `#${profileId}`}{' '}
                    <span className="module-status available">
                      {t(REVIEW_STATUS_LABELS.CONFIRMED)}
                    </span>
                  </p>

                  <JobAdField
                    value={jobAd}
                    onChange={setJobAd}
                    maxLength={COVER_LETTER_MAX_JOB_AD_LENGTH}
                  />

                  <div className="cover-requirements">
                    {coverRequirementsCurrent ? (
                      <details>
                        <summary>
                          ✓ {coverRequirements.length}{' '}{t("Anforderungen erkannt – das Anschreiben geht gezielt auf die Pflichtanforderungen ein, die dein Profil belegt.")}
                        </summary>

                        <RequirementList requirements={coverRequirements} compact />
                      </details>
                    ) : (
                      <>
                        <button
                          type="button"
                          className="text-button"
                          onClick={detectCoverRequirements}
                          disabled={coverRequirementsLoading || !jobAd.trim()}
                        >
                          {coverRequirementsLoading
                            ? t("Anforderungen werden erkannt ...")
                            : t("Anforderungen erkennen")}
                        </button>

                        <span className="cover-requirements-hint">
                          {coverRequirements
                            ? t("Die Anzeige wurde geändert. Erkenne die Anforderungen erneut.")
                            : t("Damit spricht das Anschreiben Pflichtanforderungen wie Abschluss oder Sprachniveau gezielt an.")}
                        </span>
                      </>
                    )}
                  </div>

                  <fieldset className="language-choice">
                    <legend>{t("Sprache des Anschreibens")}</legend>

                    <label>
                      <input
                        type="radio"
                        name="cover-language"
                        value="de"
                        checked={coverLanguage === 'de'}
                        onChange={() => setCoverLanguage('de')}
                      />
                      {t("Deutsch")}
                    </label>

                    <label>
                      <input
                        type="radio"
                        name="cover-language"
                        value="en"
                        checked={coverLanguage === 'en'}
                        onChange={() => setCoverLanguage('en')}
                      />
                      {t("Englisch")}
                    </label>
                  </fieldset>

                  <button
                    type="submit"
                    disabled={coverLoading}
                    className="primary-button"
                  >
                    {coverLoading
                      ? t("Anschreiben wird erstellt ...")
                      : t("Anschreiben erstellen")}
                  </button>

                  {coverLoading && (
                    <p className="cover-requirements-hint">
                      {t("Entwurf, Faktencheck und Korrektur können zusammen bis zu zwei Minuten dauern.")}
                    </p>
                  )}
                </form>
              )}

              {coverError && <p className="error" role="alert">{coverError}</p>}

              {coverLetter && (
                <section className="results">
                  <div className="card">
                    <div className="profile-section-heading">
                      <h2>{t("Dein Anschreiben")}</h2>

                      <button
                        type="button"
                        className="module-link"
                        onClick={copyCoverLetter}
                      >
                        {coverCopied ? t("Kopiert") : t("Text kopieren")}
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
                      aria-label={t("Erstelltes Anschreiben")}
                    />

                    <div className="pdf-export">
                      <h3>{t("Als PDF speichern")}</h3>
                      <p className="cover-requirements-hint">
                        {t("Oben stehen dein Name und deine Kontaktdaten aus dem Profil, darunter der Betreff, am Ende Ort und Datum. Änderungen im Textfeld kommen mit ins PDF.")}
                      </p>

                      <div className="editor-grid">
                        <label className="label editor-field half">
                          {t("Betreff")}
                          <input
                            className="text-input"
                            type="text"
                            maxLength={200}
                            value={coverSubject}
                            onChange={(e) => setCoverSubject(e.target.value)}
                          />
                        </label>

                        <label className="label editor-field half">
                          {t("Ort")}
                          <input
                            className="text-input"
                            type="text"
                            maxLength={100}
                            value={coverPlace}
                            onChange={(e) => setCoverPlace(e.target.value)}
                          />
                        </label>
                      </div>

                      <button
                        type="button"
                        className="primary-button"
                        onClick={downloadCoverLetterPdf}
                        disabled={coverPdfLoading || !coverLetter.trim()}
                      >
                        {coverPdfLoading ? t("PDF wird erstellt …") : t("PDF herunterladen")}
                      </button>

                      {coverPdfError && (
                        <p className="error pdf-error" role="alert">{coverPdfError}</p>
                      )}
                    </div>
                  </div>

                  {coverCorrections.length > 0 && (
                    <div className="info-section cover-corrections">
                      <div className="info-icon">✓</div>

                      <div>
                        <h3>{t("Automatisch korrigiert")}</h3>

                        <p>
                          {t("Diese Stellen aus dem ersten Entwurf wurden umformuliert oder entfernt, weil dein Profil sie nicht belegt oder sie nach Floskel klangen. Prüfe, ob der Text an diesen Stellen noch passt.")}
                        </p>

                        <ul>
                          {coverCorrections.map((text) => (
                            <li key={text}>{t('„{text}“', { text })}</li>
                          ))}
                        </ul>
                      </div>
                    </div>
                  )}

                  {coverWarnings.length > 0 && (
                    <div className="info-section cover-warnings">
                      <div className="info-icon">!</div>

                      <div>
                        <h3>{t("Diese Angaben bitte prüfen")}</h3>

                        <p>
                          {t("Diese Stellen sind nicht durch dein bestätigtes Profil belegt, sagen etwas in deinem Namen zu oder klingen nach Floskel. Behalte sie nur, wenn sie stimmen und du sie im Gespräch vertreten kannst.")}
                        </p>

                        <ul>
                          {coverWarnings.map((warning) => (
                            <li key={warning}>{warning}</li>
                          ))}
                        </ul>
                      </div>
                    </div>
                  )}

                  <div className="info-section">
                    <div className="info-icon">i</div>

                    <div>
                      <h3>{t("Vor dem Versenden prüfen")}</h3>

                      <p>
                        {t("Der Text ist ein KI-Entwurf auf Basis deines Profils. Lies ihn vollständig und passe ihn an. Kennst du eine Ansprechperson, ersetze die Anrede. Datum und Kontaktdaten setzt das PDF selbst.")}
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
