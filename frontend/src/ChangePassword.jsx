import { useState } from 'react';
import { API_BASE_URL, apiFetch } from './api';
import { t } from './i18n';

/** Account page: set a new password with the current one. */
export default function ChangePassword() {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');
    setMessage('');

    if (newPassword.length < 12) {
      setError(t("Das Passwort muss mindestens 12 Zeichen lang sein."));
      return;
    }
    if (newPassword !== repeat) {
      setError(t("Die beiden Passwörter stimmen nicht überein."));
      return;
    }

    setLoading(true);
    try {
      const response = await apiFetch(`${API_BASE_URL}/account/password`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ currentPassword, newPassword }),
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) {
        throw new Error(data.error || t("Das Passwort konnte nicht geändert werden. Versuche es noch einmal."));
      }
      setCurrentPassword('');
      setNewPassword('');
      setRepeat('');
      setMessage(data.message || t("Dein Passwort wurde geändert."));
    } catch (err) {
      setError(err.message || t("Das Passwort konnte nicht geändert werden. Versuche es noch einmal."));
    } finally {
      setLoading(false);
    }
  }

  return (
    <form className="card analyzer-form" onSubmit={handleSubmit}>
      <h2>{t("Passwort ändern")}</h2>
      <p className="editor-hint">
        {t("Gib dein aktuelles Passwort ein und wähle ein neues mit mindestens 12 Zeichen.")}
      </p>

      <label className="label" htmlFor="current-password">
        {t("Aktuelles Passwort")}
        <input
          id="current-password"
          className="text-input"
          type="password"
          autoComplete="current-password"
          value={currentPassword}
          onChange={(e) => setCurrentPassword(e.target.value)}
          maxLength={200}
        />
      </label>

      <label className="label" htmlFor="new-password">
        {t("Neues Passwort")}
        <input
          id="new-password"
          className="text-input"
          type="password"
          autoComplete="new-password"
          placeholder={t("Mindestens 12 Zeichen")}
          value={newPassword}
          onChange={(e) => setNewPassword(e.target.value)}
          maxLength={200}
        />
      </label>

      <label className="label" htmlFor="new-password-repeat">
        {t("Passwort wiederholen")}
        <input
          id="new-password-repeat"
          className="text-input"
          type="password"
          autoComplete="new-password"
          value={repeat}
          onChange={(e) => setRepeat(e.target.value)}
          maxLength={200}
        />
      </label>

      {error && <p className="error" role="alert">{error}</p>}
      {message && <p className="success-message" role="status">{message}</p>}

      <button
        type="submit"
        className="primary-button"
        disabled={loading || !currentPassword || !newPassword || !repeat}
      >
        {loading ? t("Wird gespeichert ...") : t("Passwort ändern")}
      </button>
    </form>
  );
}
