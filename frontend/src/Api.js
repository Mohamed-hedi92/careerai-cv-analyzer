
const API_BASE_URL = 'http://localhost:8080/api';

export async function refreshCsrfToken() {
  const response = await fetch(`${API_BASE_URL}/auth/csrf`, {
    method: 'GET',
    credentials: 'include',
  });

  if (!response.ok) {
    throw new Error('CSRF-Token konnte nicht geladen werden.');
  }

  const data = await response.json();
  return data.token;
}

export async function apiFetch(url, options = {}) {
  const method = (options.method || 'GET').toUpperCase();
  const headers = new Headers(options.headers || {});

  const unsafeMethods = ['POST', 'PUT', 'PATCH', 'DELETE'];

  if (unsafeMethods.includes(method)) {
    const token = await refreshCsrfToken();
    headers.set('X-CSRF-TOKEN', token);
  }

  return fetch(url, {
    ...options,
    method,
    headers,
    credentials: 'include',
  });
}
