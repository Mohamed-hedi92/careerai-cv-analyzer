import { getLanguage, t } from './i18n';

// Same origin as the page: in development Vite forwards /api to the backend
// (vite.config.js), in Docker nginx does (nginx.conf). VITE_API_BASE_URL
// overrides it, e.g. for a backend on another host.
export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api';

/** Fired when the backend answers 401 outside the auth endpoints: the session has expired. */
export const SESSION_EXPIRED_EVENT = 'careerai:session-expired';

export async function refreshCsrfToken() {
  const response = await fetch(`${API_BASE_URL}/auth/csrf`, {
    method: 'GET',
    credentials: 'include',
  });

  if (!response.ok) {
    throw new Error(t("CSRF-Token konnte nicht geladen werden."));
  }

  const data = await response.json();
  return data.token;
}

export async function apiFetch(url, options = {}) {
  const method = (options.method || 'GET').toUpperCase();
  const headers = new Headers(options.headers || {});

  // The backend answers its messages in this language.
  headers.set('Accept-Language', getLanguage());

  const unsafeMethods = ['POST', 'PUT', 'PATCH', 'DELETE'];

  if (unsafeMethods.includes(method)) {
    const token = await refreshCsrfToken();
    headers.set('X-CSRF-TOKEN', token);
  }

  const response = await fetch(url, {
    ...options,
    method,
    headers,
    credentials: 'include',
  });

  // /auth/me answers 401 when nobody is logged in yet, and /auth/login when
  // the password is wrong: neither means an expired session.
  if (response.status === 401 && !url.includes('/auth/')) {
    window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
  }

  return response;
}
