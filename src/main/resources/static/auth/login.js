// Login page (auth/login.html), SPEC BR-AC-1 / BR-AC-5 / BR-AC-6. Wrong email/password and the lockout
// are one shared message from the server, shown in the banner; empty fields go next to the field.
// Afterwards: back to `next` (only a path on this site, see safeNext) or the home page.

import { mountShell } from '/js/shell.js';
import { api } from '/js/api.js';
import { $ } from '/js/dom.js';
import { attachPasswordToggles, clearFieldErrors, showFieldErrors, withBusy } from '/js/form.js';
import { getCurrentUser, safeNext } from '/js/session.js';

mountShell({ variant: 'auth' });

const destination = safeNext(new URLSearchParams(location.search).get('next')) ?? '/';
const form = $('#login-form');
const banner = $('#login-error');

attachPasswordToggles(form);

// Already signed in (e.g. remembered on this browser): nothing to do here.
getCurrentUser()
  .then((user) => {
    if (user) location.replace(destination);
  })
  .catch(() => {});

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  hideBanner();
  clearFieldErrors(form);
  const body = {
    email: form.elements.email.value,
    password: form.elements.password.value,
    rememberMe: form.elements.rememberMe.checked,
  };
  try {
    await withBusy($('#login-submit'), 'Đang đăng nhập', () => api('POST', '/api/sessions', body));
    location.assign(destination);
  } catch (error) {
    const messages = showFieldErrors(form, error);
    if (messages.length) showBanner(messages.join(' '));
  }
});

// Enabled only now: before the listener exists, Enter would send the form as a plain GET.
$('#login-submit').disabled = false;

function showBanner(message) {
  $('#login-error-text').textContent = message;
  banner.hidden = false;
}

function hideBanner() {
  banner.hidden = true;
}
