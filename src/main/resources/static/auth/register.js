// Sign-up page (auth/register.html), SPEC BR-AC-1. A new account is signed in at once; errors from the
// server go next to their field (EMAIL_TAKEN included), anything else in the banner.

import { mountShell } from '/js/shell.js';
import { api } from '/js/api.js';
import { $ } from '/js/dom.js';
import { attachCounters, attachPasswordToggles, clearFieldErrors, showFieldErrors, withBusy } from '/js/form.js';
import { getCurrentUser, safeNext } from '/js/session.js';

mountShell({ variant: 'auth' });

const destination = safeNext(new URLSearchParams(location.search).get('next')) ?? '/';
const form = $('#register-form');
const banner = $('#register-error');

attachCounters(form);
attachPasswordToggles(form);

// Already signed in: an account exists, go on.
getCurrentUser()
  .then((user) => {
    if (user) location.replace(destination);
  })
  .catch(() => {});

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  banner.hidden = true;
  clearFieldErrors(form);
  const body = {
    displayName: form.elements.displayName.value,
    email: form.elements.email.value,
    password: form.elements.password.value,
    rememberMe: form.elements.rememberMe.checked,
  };
  try {
    await withBusy($('#register-submit'), 'Đang tạo tài khoản', () => api('POST', '/api/users', body));
    location.assign(destination);
  } catch (error) {
    const messages = showFieldErrors(form, error);
    if (messages.length) {
      $('#register-error-text').textContent = messages.join(' ');
      banner.hidden = false;
    }
  }
});

// Enabled only now: before the listener exists, Enter would send the form as a plain GET.
$('#register-submit').disabled = false;
