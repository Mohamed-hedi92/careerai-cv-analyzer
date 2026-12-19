// The reset link in the e-mail ends in #reset=<token>; the fragment never
// reaches a server.

/** The token from the reset link (#reset=…), or null. */
export function readResetToken() {
  const match = window.location.hash.match(/^#reset=([A-Za-z0-9_-]{20,100})$/);
  return match ? match[1] : null;
}

/** Removes the token from the address bar and the history entry. */
export function clearResetTokenFromUrl() {
  window.history.replaceState(null, '', window.location.pathname + window.location.search);
}
