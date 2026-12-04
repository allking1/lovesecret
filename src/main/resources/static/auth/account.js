// Account page (auth/account.html), SPEC BR-AC-3 / BR-AC-4: change display name, change password, log out.

import { mountShell } from '/js/shell.js';
import { api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import {
  attachCounters,
  attachPasswordToggles,
  clearFieldErrors,
  hidePasswords,
  showFieldErrors,
  withBusy,
} from '/js/form.js';
import { toast } from '/js/toast.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';

const shell = mountShell({ variant: 'app', nav: false, bell: false });
const main = $('#main');
const nameForm = $('#name-form');
const passwordForm = $('#password-form');

attachPasswordToggles(passwordForm);

function show(me) {
  shell.setUser(me);
  $('#account-email').textContent = me.email;
  nameForm.elements.displayName.value = me.displayName;
  // Lets password managers file the new password under the right account.
  passwordForm.elements.username.value = me.email;
  attachCounters(nameForm);
  for (const button of [$('#name-submit'), $('#password-submit')]) button.disabled = false;
  main.removeAttribute('aria-busy');
}

function showLoadError(error) {
  main.removeAttribute('aria-busy');
  main.replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: error.message }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: () => location.reload() }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}

nameForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  clearFieldErrors(nameForm);
  try {
    const me = await withBusy($('#name-submit'), 'Đang đổi tên', () =>
      api('PATCH', '/api/users/me', { displayName: nameForm.elements.displayName.value }),
    );
    nameForm.elements.displayName.value = me.displayName;
    nameForm.elements.displayName.dispatchEvent(new Event('input'));
    shell.setUser(me);
    toast(`Đã đổi tên thành ${me.displayName}.`);
  } catch (error) {
    handleError(nameForm, error);
  }
});

passwordForm.addEventListener('submit', async (event) => {
  event.preventDefault();
  clearFieldErrors(passwordForm);
  const body = {
    currentPassword: passwordForm.elements.currentPassword.value,
    newPassword: passwordForm.elements.newPassword.value,
  };
  try {
    await withBusy($('#password-submit'), 'Đang đổi mật khẩu', () => api('PUT', '/api/users/me/password', body));
    passwordForm.elements.currentPassword.value = '';
    passwordForm.elements.newPassword.value = '';
    hidePasswords(passwordForm);
    toast('Đã đổi mật khẩu.');
  } catch (error) {
    handleError(passwordForm, error);
  }
});

$('#logout').addEventListener('click', async (event) => {
  try {
    await withBusy(event.currentTarget, 'Đang đăng xuất', () => api('DELETE', '/api/sessions/current'));
    location.assign('/');
  } catch (error) {
    toast(error.message, { type: 'error' });
  }
});

/** Field errors next to the field; anything else (e.g. LOGIN_LOCKED) as an error toast. */
function handleError(form, error) {
  if (redirectIfSignedOut(error)) return;
  for (const message of showFieldErrors(form, error)) toast(message, { type: 'error' });
}

// Listeners are in place before this await, so a submit can never fall back to a plain GET form.
try {
  const me = await requireUser();
  show(me);
  showNavIfPaired();
} catch (error) {
  showLoadError(error);
}

/** The feature navigation only makes sense once paired (SPEC §8); without it the page works the same. */
async function showNavIfPaired() {
  try {
    if (await getCurrentCouple()) shell.showNav();
  } catch (error) {
    console.error(error);
  }
}
