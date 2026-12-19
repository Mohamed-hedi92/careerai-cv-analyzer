import { getLanguage, t } from './i18n';

// Same origin as the page: in development Vite forwards /api to the backend
// (vite.config.js), in Docker nginx does (nginx.conf). VITE_API_BASE_URL
// overrides it, e.g. for a backend on another host.
export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api';

/** Fired when the backend answers 401 outside the auth endpoints: the session has expired. */
export const SESSION_EXPIRED_EVENT = 'careerai:session-expired';

// Requests belong to the session that sent them. endSession() at logout ends
// them: a response that comes back later (an AI request can take two
// minutes) is dropped instead of landing in the next user's view.
let sessionGeneration = 0;
let sessionController = new AbortController();

/** Cancels every request of the current session; their answers are dropped. */
export function endSession() {
  sessionGeneration += 1;
  sessionController.abort();
  sessionController = new AbortController();
}

/** A promise that never settles: the caller's then, catch and finally never run. */
function dropped() {
  return new Promise(() => {});
}

/** Reading the body of an old session's response is dropped as well. */
function guardBody(response, generation) {
  for (const method of ['json', 'text', 'blob', 'arrayBuffer']) {
    const read = response[method].bind(response);
    response[method] = async () => {
      try {
        const value = await read();
        return generation === sessionGeneration ? value : dropped();
      } catch (error) {
        if (generation !== sessionGeneration) {
          return dropped();
        }
        throw error;
      }
    };
  }
  return response;
}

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
  const generation = sessionGeneration;
  const signal = sessionController.signal;
  const method = (options.method || 'GET').toUpperCase();
  const headers = new Headers(options.headers || {});

  // The backend answers its messages in this language.
  headers.set('Accept-Language', getLanguage());

  const unsafeMethods = ['POST', 'PUT', 'PATCH', 'DELETE'];

  if (unsafeMethods.includes(method)) {
    const token = await refreshCsrfToken();
    if (generation !== sessionGeneration) {
      return dropped();
    }
    headers.set('X-CSRF-TOKEN', token);
  }

  let response;
  try {
    response = await fetch(url, {
      ...options,
      method,
      headers,
      credentials: 'include',
      signal,
    });
  } catch (error) {
    if (generation !== sessionGeneration) {
      return dropped();
    }
    throw error;
  }

  if (generation !== sessionGeneration) {
    return dropped();
  }

  // /auth/me answers 401 when nobody is logged in yet, and /auth/login when
  // the password is wrong: neither means an expired session.
  if (response.status === 401 && !url.includes('/auth/')) {
    window.dispatchEvent(new Event(SESSION_EXPIRED_EVENT));
  }

  return guardBody(response, generation);
}
