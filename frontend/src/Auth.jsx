import { useState } from 'react';
import { API_BASE_URL, apiFetch } from './api';
import './Auth.css';
import Privacy from './Privacy';
import LanguageSwitch from './LanguageSwitch';
import { t } from './i18n';

const AUTH_API_URL = `${API_BASE_URL}/auth`;

export default function Auth({ onAuthSuccess, notice = '', language, onLanguageChange }) {
  const [mode, setMode] = useState('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [inviteCode, setInviteCode] = useState('');
  const [showPrivacy, setShowPrivacy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState(notice);

  const isLogin = mode === 'login';
  const isForgot = mode === 'forgot';

  async function handleSubmit(event) {
    event.preventDefault();

    setError('');
    setMessage('');

    const normalizedEmail = email.trim().toLowerCase();

    if (!normalizedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)) {
      setError(t("Bitte gib eine gültige E-Mail-Adresse ein."));
      return;
    }

    if (isForgot) {
      await requestReset(normalizedEmail);
      return;
    }

    if (password.length < 12) {
      setError(t("Das Passwort muss mindestens 12 Zeichen lang sein."));
      return;
    }

    setLoading(true);

    try {
      const response = await apiFetch(
        `${AUTH_API_URL}/${isLogin ? 'login' : 'register'}`,
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
          },
          body: JSON.stringify(
            isLogin
              ? { email: normalizedEmail, password }
              : { email: normalizedEmail, password, inviteCode: inviteCode.trim() }
          ),
        }
      );

      const data = await response.json().catch(() => ({}));

      if (!response.ok) {
        throw new Error(
          data.message || data.error || t("Die Anfrage konnte nicht verarbeitet werden.")
        );
      }

      if (isLogin) {
        onAuthSuccess(data);
      } else {
        setMessage(
          data.message || t("Registrierung erfolgreich. Du kannst dich jetzt anmelden.")
        );
        setMode('login');
        setPassword('');
      }
    } catch (err) {
      setError(err.message || t("Keine Verbindung zum Server. Prüfe deine Internetverbindung und versuche es noch einmal."));
    } finally {
      setLoading(false);
    }
  }

  async function requestReset(normalizedEmail) {
    setLoading(true);
    try {
      const response = await apiFetch(`${AUTH_API_URL}/password-reset/request`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: normalizedEmail }),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) {
        throw new Error(data.error || t("Die Anfrage konnte nicht verarbeitet werden."));
      }
      setMessage(data.message || t("Wenn es ein Konto mit dieser Adresse gibt, ist eine E-Mail mit einem Link unterwegs. Er gilt eine Stunde."));
    } catch (err) {
      setError(err.message || t("Keine Verbindung zum Server. Prüfe deine Internetverbindung und versuche es noch einmal."));
    } finally {
      setLoading(false);
    }
  }

  function switchMode(nextMode) {
    setMode(nextMode);
    setError('');
    setMessage('');
    setPassword('');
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
          <h1>
            {isForgot ? t("Passwort vergessen") : isLogin ? t("Willkommen zurück") : t("Konto erstellen")}
          </h1>
          <p>
            {isForgot
              ? t("Gib die E-Mail-Adresse deines Kontos ein. Du bekommst einen Link, mit dem du ein neues Passwort festlegst.")
              : isLogin
                ? t("Melde dich an, um deinen persönlichen Arbeitsbereich zu öffnen.")
                : t("Erstelle dein Konto und starte mit CareerAI.")}
          </p>
        </div>

        {error && (
          <div className="auth-message auth-error" role="alert">
            {error}
          </div>
        )}

        {message && (
          <div className="auth-message auth-success" role="status">
            {message}
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <label htmlFor="auth-email">{t("E-Mail-Adresse")}</label>
          <input
            id="auth-email"
            type="email"
            autoComplete="email"
            placeholder="name@example.com"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            required
          />

          {!isForgot && (
            <>
              <label htmlFor="auth-password">{t("Passwort")}</label>
              <input
                id="auth-password"
                type="password"
                autoComplete={isLogin ? 'current-password' : 'new-password'}
                placeholder={t("Mindestens 12 Zeichen")}
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                minLength={12}
                required
              />
            </>
          )}

          {mode === 'register' && (
            <>
              <label htmlFor="auth-invite">{t("Einladungscode")}</label>
              <input
                id="auth-invite"
                type="text"
                autoComplete="off"
                placeholder={t("Den Code hast du mit der Einladung bekommen")}
                value={inviteCode}
                onChange={(event) => setInviteCode(event.target.value)}
                maxLength={100}
              />
            </>
          )}

          <button
            className="auth-submit"
            type="submit"
            disabled={loading}
          >
            {isForgot
              ? (loading ? t("Wird gesendet …") : t("Link anfordern"))
              : loading
                ? (isLogin ? t("Anmeldung läuft …") : t("Konto wird erstellt …"))
                : isLogin
                  ? t("Anmelden")
                  : t("Konto erstellen")}
          </button>
        </form>

        {isLogin && (
          <div className="auth-switch">
            <button type="button" onClick={() => switchMode('forgot')}>
              {t("Passwort vergessen?")}
            </button>
          </div>
        )}

        <div className="auth-switch">
          {isLogin ? (
            <>
              {t("Noch kein Konto?")}{' '}
              <button type="button" onClick={() => switchMode('register')}>
                {t("Jetzt registrieren")}
              </button>
            </>
          ) : (
            <>
              {t("Bereits registriert?")}{' '}
              <button type="button" onClick={() => switchMode('login')}>
                {t("Zur Anmeldung")}
              </button>
            </>
          )}
        </div>

        <div className="auth-switch">
          <button
            type="button"
            onClick={() => setShowPrivacy((shown) => !shown)}
            aria-expanded={showPrivacy}
          >
            {showPrivacy ? t("Datenschutz ausblenden") : t("Datenschutz")}
          </button>
        </div>

        {showPrivacy && <Privacy />}
      </section>
    </main>
  );
}