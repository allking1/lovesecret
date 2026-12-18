// Account page (auth/account.html), SPEC BR-AC-3 / BR-AC-4: change display name, change password, log out.
// Slice 10 (SPEC §5.7):
// - "Kỷ niệm": a link to breakup/archives.html once the caller has an archive (BR-BR-7).
// - "Cặp đôi", last on the page, only when paired: the partner's name and "Chia tay" (asks first,
//   BR-BR-1). While PAUSED the row says how long is left to go back, from the server's remainingMs
//   (never the user's clock), with "Khôi phục" for the one who pressed it (BR-BR-3); when the time is
//   up the page reloads, and the server records the end (late ENDED, BR-BR-3). Refreshed every 30 s
//   while visible, so a breakup or restore by the partner shows up.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { confirmDialog } from '/js/dialog.js';
import { $, el, icon } from '/js/dom.js';
import { formatLocalDate, formatRemaining } from '/js/format.js';
import { everyWhileVisible } from '/js/refresh.js';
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

const shell = mountShell({ variant: 'app', nav: false });
const main = $('#main');
const nameForm = $('#name-form');
const passwordForm = $('#password-form');
const REFRESH_MS = 30_000;

/**
 * The couple as last shown. A background refresh must not undo what "Chia tay" or "Khôi phục" just
 * did: `version` moves on around each of them, and a refresh that saw it move throws its answer away.
 */
const couple = { current: null, deadline: 0, timer: null, note: null, version: 0, pending: 0, refreshing: false };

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
  loadCouple();
  loadArchives();
} catch (error) {
  showLoadError(error);
}

// ---------- Kỷ niệm ----------

/** The link shows only when there is an archive; failing to know just leaves it out. */
async function loadArchives() {
  try {
    const page = await api('GET', '/api/archives');
    const count = page.items.length;
    if (count === 0) return;
    $('#archives-link').firstChild.textContent = page.hasMore ? 'Xem kỷ niệm' : `Xem ${count} kỷ niệm`;
    $('#archives-section').hidden = false;
  } catch (error) {
    if (!redirectIfSignedOut(error)) console.error(error);
  }
}

// ---------- Cặp đôi ----------

/** The feature navigation and this section only make sense once paired (SPEC §8). */
async function loadCouple() {
  try {
    const current = await getCurrentCouple();
    if (!current) return;
    shell.showNav();
    showCouple(current);
    everyWhileVisible(refreshCouple, REFRESH_MS);
  } catch (error) {
    if (!redirectIfSignedOut(error)) console.error(error);
  }
}

/** The row for the couple as the server sees it: together (with "Chia tay") or paused. */
function showCouple(current, { focus = false } = {}) {
  const body = $('#couple-body');
  // The button that was pressed is gone (and lost focus while busy): focus the one that replaced it.
  const hadFocus = focus || body.contains(document.activeElement);
  couple.current = current;
  stopCountdown();
  const partner = current.partner.displayName;
  const name = el('span', { class: 'couple-row__name', text: partner });
  let note;
  let action = null;
  if (current.status === 'PAUSED') {
    note = el('span', { class: 'couple-row__note', role: 'timer' });
    if (current.breakup.initiatedByMe) {
      action = el('button', { type: 'button', class: 'btn btn--primary', onClick: (event) => restore(event.currentTarget) }, icon('i-restore'), 'Khôi phục');
    }
    startCountdown(note, current.breakup);
  } else {
    note = el('span', { class: 'couple-row__note', text: `từ ${formatLocalDate(current.startedOn)}` });
    action = el('button', { type: 'button', class: 'btn btn--secondary', onClick: (event) => breakUp(event.currentTarget) }, icon('i-heart-break'), 'Chia tay');
  }
  body.replaceChildren(el('div', { class: 'couple-row' }, el('div', { class: 'couple-row__who' }, name, note), action));
  $('#couple-section').hidden = false;
  if (hadFocus) action?.focus();
}

/** "Còn 2 ngày 5 giờ để bạn quay lại", counted from the server's remainingMs; time up: reload. */
function startCountdown(note, breakup) {
  couple.note = note;
  couple.deadline = performance.now() + breakup.remainingMs;
  const tick = () => {
    const left = couple.deadline - performance.now();
    if (left <= 0) {
      stopCountdown();
      location.reload();
      return;
    }
    const remaining = formatRemaining(left);
    const text = breakup.initiatedByMe
      ? `Còn ${remaining} để bạn quay lại`
      : `${couple.current.partner.displayName} đã bấm chia tay, còn ${remaining} để quay lại`;
    if (note.textContent !== text) note.textContent = text;
  };
  tick();
  couple.timer = setInterval(tick, 1000);
}

function stopCountdown() {
  clearInterval(couple.timer);
  couple.timer = null;
}

/** Run "Chia tay" or "Khôi phục" (see `couple.version`). */
async function act(task) {
  couple.version++;
  couple.pending++;
  try {
    return await task();
  } finally {
    couple.pending--;
    couple.version++;
  }
}

/** BR-BR-1: asks first, saying what stays and for how long the way back is open. */
async function breakUp(button) {
  const partner = couple.current.partner.displayName;
  const sure = await confirmDialog({
    title: `Chia tay ${partner}?`,
    message: 'Trong 3 ngày tới bạn vẫn có thể quay lại. Sau đó chỉ những trang bạn viết và những gì bạn đã lưu được giữ lại trong Kỷ niệm.',
    confirmLabel: 'Chia tay',
    confirmIcon: 'i-heart-break',
    danger: true,
  });
  if (!sure) return;
  try {
    const result = await act(() => withBusy(button, 'Đang chia tay', () => api('POST', '/api/couples/current/breakup')));
    showCouple({ ...couple.current, status: result.status, breakup: result.breakup }, { focus: true });
    toast(`Đã tạm ngưng. Bạn có ${formatRemaining(result.breakup.remainingMs)} để quay lại.`);
  } catch (error) {
    coupleActionError(error);
  }
}

/** BR-BR-3: only the one who pressed "Chia tay", within the time left. */
async function restore(button) {
  try {
    const result = await act(() => withBusy(button, 'Đang khôi phục', () => api('POST', '/api/couples/current/restore')));
    showCouple({ ...couple.current, status: result.status, breakup: result.breakup }, { focus: true });
    toast('Đã khôi phục, hai bạn lại bên nhau.');
  } catch (error) {
    coupleActionError(error);
  }
}

/**
 * The server said no: its message, then what is true now (the partner pressed first, the time ran
 * out). No couple any more: reload, so the page shows the Kỷ niệm instead.
 */
function coupleActionError(error) {
  if (redirectIfSignedOut(error)) return;
  if (error instanceof ApiError && error.code === 'NOT_IN_COUPLE') return location.reload();
  toast(error?.message || 'Đã có lỗi xảy ra, vui lòng thử lại sau.', { type: 'error' });
  refreshCouple();
}

/** What is true now: the partner may have pressed "Chia tay" or "Khôi phục", or the time ran out. */
async function refreshCouple() {
  if (couple.refreshing || couple.pending > 0) return;
  couple.refreshing = true;
  const startedAt = couple.version;
  try {
    const current = await getCurrentCouple();
    if (couple.version !== startedAt || couple.pending > 0) return;
    if (!current) return location.reload(); // ENDED meanwhile: the page shows the Kỷ niệm
    const before = couple.current;
    const same =
      current.status === before.status && Boolean(current.breakup?.initiatedByMe) === Boolean(before.breakup?.initiatedByMe);
    if (!same) showCouple(current);
    else if (current.breakup) couple.deadline = performance.now() + current.breakup.remainingMs;
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (!redirectIfSignedOut(error)) console.error(error);
  } finally {
    couple.refreshing = false;
  }
}
