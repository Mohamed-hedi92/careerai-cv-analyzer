import { useState } from 'react';
import { API_BASE_URL, apiFetch } from './api';
import './Auth.css';
import LanguageSwitch from './LanguageSwitch';
import { t } from './i18n';

/** Opened from the reset link in the e-mail: set a new password. */
export default function ResetPassword({ token, onDone, language, onLanguageChange }) {
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');

    if (password.length < 12) {
      setError(t("Das Passwort muss mindestens 12 Zeichen lang sein."));
      return;
    }
    if (password !== repeat) {
      setError(t("Die beiden Passwörter stimmen nicht überein."));
      return;
    }

    setLoading(true);
    try {
      const response = await apiFetch(`${API_BASE_URL}/auth/password-reset/confirm`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ token, password }),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) {
        throw new Error(data.error || t("Die Anfrage konnte nicht verarbeitet werden."));
      }
      onDone(data.message || t("Dein Passwort wurde geändert. Melde dich mit dem neuen an."));
    } catch (err) {
      setError(err.message || t("Keine Verbindung zum Server. Prüfe deine Internetverbindung und versuche es noch einmal."));
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-card">
        <div className="auth-top">
          <div className="auth-brand">
            <div className="auth-brand-icon">C</div>
            <span>CareerAI</span>
          </div>
          <LanguageSwitch language={language} onChange={onLanguageChange} />
        </div>

        <div className="auth-heading">
          <h1>{t("Neues Passwort festlegen")}</h1>
          <p>{t("Wähle ein neues Passwort für dein Konto. Der Link gilt nur einmal.")}</p>
        </div>

        {error && (
          <div className="auth-message auth-error" role="alert">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <label htmlFor="reset-password">{t("Neues Passwort")}</label>
          <input
            id="reset-password"
            type="password"
            autoComplete="new-password"
            placeholder={t("Mindestens 12 Zeichen")}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            minLength={12}
            maxLength={200}
            required
          />

          <label htmlFor="reset-repeat">{t("Passwort wiederholen")}</label>
          <input
            id="reset-repeat"
            type="password"
            autoComplete="new-password"
            value={repeat}
            onChange={(event) => setRepeat(event.target.value)}
            minLength={12}
            maxLength={200}
            required
          />

          <button className="auth-submit" type="submit" disabled={loading}>
            {loading ? t("Wird gespeichert ...") : t("Passwort speichern")}
          </button>
        </form>

        <div className="auth-switch">
          <button type="button" onClick={() => onDone('')}>
            {t("Zur Anmeldung")}
          </button>
        </div>
      </section>
    </main>
  );
}
