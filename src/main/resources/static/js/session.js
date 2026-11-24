// Who is signed in, and sending visitors to the login page (SPEC §5.1).
//
//   const me = await requireUser();          // pages that need login: redirects, never returns null
//   const me = await getCurrentUser();       // pages for both: null when nobody is signed in
//   catch (e) { if (redirectIfSignedOut(e)) return; … }   // a later call found the session gone
//
// The 401 redirect lives here, not in api.js: the login page itself gets 401 BAD_CREDENTIALS.

import { api, ApiError } from './api.js';

const LOGIN_PAGE = '/auth/login.html';

/**
 * The signed-in user, or null. An expired session with a remember-me cookie is signed in again by
 * the server on this very call (BR-AC-6). Other failures (network, 5xx) are thrown.
 * @returns {Promise<{email: string, displayName: string} | null>}
 */
export async function getCurrentUser() {
  try {
    return await api('GET', '/api/users/me');
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null;
    throw error;
  }
}

/**
 * The signed-in user; when there is none, go to the login page (which comes back here afterwards)
 * and never resolve, so the page stops building.
 */
export async function requireUser() {
  const user = await getCurrentUser();
  if (user) return user;
  goToLogin();
  return new Promise(() => {});
}

/** Go to the login page; after logging in the user comes back to the current page. */
export function goToLogin() {
  const here = location.pathname + location.search;
  location.assign(`${LOGIN_PAGE}?next=${encodeURIComponent(here)}`);
}

/**
 * For calls made after the page loaded: if the session ended meanwhile (401), go to the login page.
 * @returns {boolean} true when it redirected (the caller should stop)
 */
export function redirectIfSignedOut(error) {
  if (!(error instanceof ApiError) || error.status !== 401) return false;
  goToLogin();
  return true;
}

/**
 * The `next` parameter, only if it is a path on this site; otherwise null (no open redirect).
 * Accepts "/auth/account.html?x=1"; rejects "https://…", "//evil.com", "/\evil.com" and anything with
 * whitespace or control characters (browsers drop tabs/newlines, so "/\t/evil.com" would become
 * "//evil.com").
 * @param {string | null | undefined} value
 * @returns {string | null}
 */
export function safeNext(value) {
  if (typeof value !== 'string' || !value.startsWith('/')) return null;
  if (value.startsWith('//') || value.startsWith('/\\')) return null;
  if (/[\s\u0000-\u001F\u007F]/.test(value)) return null;
  try {
    if (new URL(value, location.origin).origin !== location.origin) return null;
  } catch {
    return null;
  }
  return value;
}
