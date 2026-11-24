// Single entry point for calling the backend (SPEC §2).
// - Sends/receives JSON, keeps the session cookie (same origin).
// - Adds the CSRF header on every write request. Spring Security (SPA mode) puts the token in
//   the LOVESECRET_XSRF cookie on every response, including the page load itself; we copy it
//   into the X-XSRF-TOKEN header. If the cookie was missing or has just changed (e.g. after
//   login), the server answers 403 CSRF_INVALID together with a fresh cookie, so we retry once.
// - Throws ApiError with {status, code, message, fields} so pages can show `message`
//   and highlight `fields`.
// - Never redirects on 401 by itself: the login page gets 401 BAD_CREDENTIALS too. Pages that need
//   login use requireUser() / redirectIfSignedOut() from js/session.js.

// Must match SecurityConfig.CSRF_COOKIE / CSRF_HEADER.
const CSRF_COOKIE = 'LOVESECRET_XSRF';
const CSRF_HEADER = 'X-XSRF-TOKEN';
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

export class ApiError extends Error {
  constructor(status, code, message, fields = null) {
    super(message);
    this.status = status;
    this.code = code;
    this.fields = fields;
  }
}

function readCookie(name) {
  const prefix = name + '=';
  const found = document.cookie.split('; ').find((c) => c.startsWith(prefix));
  return found ? decodeURIComponent(found.slice(prefix.length)) : null;
}

async function send(method, path, body) {
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (!SAFE_METHODS.has(method)) {
    const token = readCookie(CSRF_COOKIE);
    if (token) headers[CSRF_HEADER] = token;
  }

  let response;
  try {
    response = await fetch(path, {
      method,
      headers,
      credentials: 'same-origin',
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', 'Không kết nối được tới máy chủ.');
  }

  const text = await response.text();
  return { response, data: text ? safeJson(text) : null };
}

/**
 * Call the API. Returns the parsed JSON body (or null for empty responses).
 * @param {string} method HTTP method, e.g. 'GET', 'POST'
 * @param {string} path   e.g. '/api/status'
 * @param {object} [body] request body, sent as JSON
 */
export async function api(method, path, body) {
  method = method.toUpperCase();
  let { response, data } = await send(method, path, body);

  // Missing or outdated CSRF token: the 403 response already carried a fresh cookie. Retry once.
  if (response.status === 403 && data?.code === 'CSRF_INVALID' && !SAFE_METHODS.has(method)) {
    ({ response, data } = await send(method, path, body));
  }

  if (!response.ok) {
    throw new ApiError(
      response.status,
      data?.code ?? 'UNKNOWN_ERROR',
      data?.message ?? 'Đã có lỗi xảy ra, vui lòng thử lại sau.',
      data?.fields ?? null,
    );
  }
  return data;
}

function safeJson(text) {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}
