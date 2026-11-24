// Pairing page (pairing/pair.html), SPEC §5.1: the caller's code (copy, change: BR-PC-1..3), the
// "receive pair requests" switch (BR-PR-13), invitations sent to the caller (accept, decline,
// decline all: BR-PR-9..12) and either the send form (BR-PR-1..6) or the caller's own pending
// invitation (cancel: BR-PR-7).
//
// The page refreshes every 30 s while the tab is visible and as soon as the user comes back to it,
// so an invitation (or the partner accepting ours) shows up without a reload. A refresh never
// touches the code being typed. Once the caller is in a couple the page sends them home.

import { mountShell } from '/js/shell.js';
import { api, ApiError } from '/js/api.js';
import { $, $$, el, icon } from '/js/dom.js';
import { clearFieldErrors, showFieldErrors, withBusy } from '/js/form.js';
import { confirmDialog } from '/js/dialog.js';
import { toast } from '/js/toast.js';
import { formatPairCode, formatRemaining } from '/js/format.js';
import { attachInviteCopy } from '/js/invite-card.js';
import { attachPairCodeInput } from '/js/pair-code-input.js';
import { everyWhileVisible } from '/js/refresh.js';
import { JUST_PAIRED_KEY, getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';

const REFRESH_MS = 30_000;
const SOON_MS = 12 * 3600 * 1000; // under 12 hours left: the time turns red (display only)
const LEAVE_FALLBACK_MS = 600; // a hidden tab runs no animation, so animationend may never come

const shell = mountShell({ variant: 'app', nav: false, bell: false });
const main = $('#main');
const invite = $('#invite');
const form = $('#send-form');
const letters = $('#letters');
const acceptSwitch = $('#accept-requests');
const codeInput = $('#partner-code');
const entry = attachPairCodeInput(codeInput);

/** What the server last told us. */
const state = { code: null, incoming: [], outgoing: null };
let stopRefresh = () => {};
let leaving = false;

// A background refresh must not overwrite what a user action just changed: its data may have been
// read before that action committed (the old code, no outgoing invitation yet). `version` moves on
// at the start and the end of every action, and a refresh that saw it move, or ran while an action
// was pending, throws its result away.
let version = 0;
let pending = 0;

start();

async function start() {
  try {
    const me = await requireUser();
    shell.setUser(me);
    acceptSwitch.checked = me.acceptPairRequests;
    const data = await fetchState({ pairedMeanwhile: false });
    if (!data) return;
    Object.assign(state, data);
    render({ announce: false });
    for (const control of [$('#copy-code'), acceptSwitch, $('#send-submit')]) control.disabled = false;
    main.removeAttribute('aria-busy');
    stopRefresh = everyWhileVisible(refresh, REFRESH_MS);
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

/** Run a user action that changes data on the server (see `version`). */
async function act(task) {
  version++;
  pending++;
  try {
    return await task();
  } finally {
    pending--;
    version++;
  }
}

/**
 * Everything the page shows. Null when the caller is already in a couple: the page is leaving.
 * @param {{pairedMeanwhile: boolean}} options true on a refresh: the couple was formed while the
 *   page was open, so the home page plays the couple seal animation
 */
async function fetchState({ pairedMeanwhile }) {
  const [couple, code, incoming, outgoing] = await Promise.all([
    getCurrentCouple(),
    api('GET', '/api/users/me/pair-code'),
    listAll('incoming'),
    listAll('outgoing'),
  ]);
  if (couple) {
    goHome(pairedMeanwhile);
    return null;
  }
  // BR-PR-2: at most one live outgoing request.
  return { code, incoming, outgoing: outgoing[0] ?? null };
}

/** Every live request in one direction, following the cursor (BR-PR-9: there can be several). */
async function listAll(direction) {
  const items = [];
  let cursor = null;
  for (;;) {
    const query = cursor ? `&cursor=${encodeURIComponent(cursor)}` : '';
    const page = await api('GET', `/api/pair-requests?direction=${direction}${query}`);
    items.push(...page.items);
    if (!page.hasMore || !page.nextCursor || page.nextCursor === cursor) return items;
    cursor = page.nextCursor;
  }
}

/** Show what is true now. False when the page is leaving (the caller is in a couple). */
async function refresh() {
  if (leaving) return false;
  const startedAt = version;
  try {
    const data = await fetchState({ pairedMeanwhile: true });
    if (!data) return false;
    if (version === startedAt && pending === 0) {
      Object.assign(state, data);
      render({ announce: true });
    }
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error)) return false;
    console.error(error);
  }
  return true;
}

function goHome(playSeal) {
  leaving = true;
  stopRefresh();
  if (playSeal) {
    try {
      sessionStorage.setItem(JUST_PAIRED_KEY, '1');
    } catch {
      // storage blocked: the home page simply shows the seal without the animation
    }
  }
  location.replace('/');
}

// ---------------------------------------------------------------- rendering

function render({ announce }) {
  renderCode();
  renderIncoming({ announce });
  renderSend();
}

function renderCode() {
  const { pairCode, remainingChangesToday } = state.code;
  $('#code-left').textContent = pairCode.slice(0, 4);
  $('#code-right').textContent = pairCode.slice(4);
  $('#code-text').textContent = formatPairCode(pairCode);
  $('#code-quota').textContent =
    remainingChangesToday > 0 ? `Còn ${remainingChangesToday} lần đổi hôm nay` : 'Hôm nay đã hết lượt đổi';
  invite.classList.remove('invite-card--busy');
  invite.removeAttribute('aria-busy');
  $('#copy-code').disabled = false;
  $('#change-code').disabled = remainingChangesToday <= 0;
}

function setCodeBusy() {
  invite.classList.add('invite-card--busy');
  invite.setAttribute('aria-busy', 'true');
  $('#copy-code').disabled = true;
  $('#change-code').disabled = true;
}

/**
 * @param {{announce: boolean}} options true when new invitations arriving should be said out loud
 *   (they also lock the send form, BR-PR-3, possibly while the user is typing)
 */
function renderIncoming({ announce }) {
  const requests = state.incoming;
  $('#incoming').hidden = requests.length === 0;
  $('#decline-all').hidden = requests.length < 2;

  const known = new Set($$('.letter', letters).map((node) => node.dataset.id));
  const arrived = requests.filter((r) => !known.has(String(r.id))).length;
  if (announce && arrived > 0) $('#incoming-status').textContent = `Có ${arrived} thư mời mới.`;

  // Same letters as before: only refresh the times, so focus and the stack stay put.
  const key = requests.map((r) => r.id).join(',');
  if (letters.dataset.key === key) {
    for (const request of requests) {
      $(`[data-id="${request.id}"] .expiry`, letters)?.replaceWith(expiry(request.expiresAt));
    }
    return;
  }
  // Rebuilding drops the focused button: put focus back on the same button of the same letter.
  const focused = document.activeElement?.closest('[data-action]');
  const focusedLetter = focused && letters.contains(focused) ? focused.closest('.letter').dataset.id : null;
  letters.dataset.key = key;
  letters.replaceChildren(...requests.map(letter));
  if (focusedLetter) $(`[data-id="${focusedLetter}"] [data-action="${focused.dataset.action}"]`, letters)?.focus();
}

function letter(request) {
  const name = request.counterpart.displayName;
  const node = el('article', { class: 'letter', 'aria-label': `Lời mời từ ${name}`, dataset: { id: String(request.id) } });
  const decline = el(
    'button',
    { type: 'button', class: 'btn btn--quiet', dataset: { action: 'decline' } },
    'Từ chối',
    el('span', { class: 'visually-hidden', text: ` lời mời của ${name}` }),
  );
  const accept = el(
    'button',
    { type: 'button', class: 'btn btn--secondary', dataset: { action: 'accept' } },
    icon('i-link'),
    'Ghép đôi',
    el('span', { class: 'visually-hidden', text: ` với ${name}` }),
  );
  decline.addEventListener('click', () => declineOne(request, node, decline));
  accept.addEventListener('click', () => acceptOne(request, accept));
  node.append(
    el('span', { class: 'letter__seal', 'aria-hidden': 'true', text: initial(name) }),
    el('div', { class: 'letter__body' }, el('span', { class: 'letter__name', text: name }), expiry(request.expiresAt)),
    el('div', { class: 'letter__footer' }, decline, accept),
  );
  return node;
}

function initial(name) {
  return (Array.from(name.trim())[0] ?? '').toLocaleUpperCase('vi');
}

/** "Còn 2 ngày 5 giờ" with a clock; red under 12 hours. The server decides expiry (BR-PR-8). */
function expiry(expiresAt) {
  const left = new Date(expiresAt) - Date.now();
  const remaining = formatRemaining(left);
  return el(
    'span',
    { class: left < SOON_MS ? 'expiry expiry--soon' : 'expiry' },
    icon('i-clock', { size: 'sm' }),
    remaining ? `Còn ${remaining}` : 'Sắp hết hạn',
  );
}

function renderSend() {
  const outgoing = state.outgoing;
  form.hidden = Boolean(outgoing);
  $('#outgoing').hidden = !outgoing;
  $('#send-title').textContent = outgoing ? 'Đang chờ trả lời' : 'Mã của người ấy';
  if (outgoing) {
    $('#outgoing-name').textContent = outgoing.counterpart.displayName;
    $('#outgoing-expiry').replaceWith(Object.assign(expiry(outgoing.expiresAt), { id: 'outgoing-expiry' }));
    return;
  }
  // BR-PR-3: invitations waiting for an answer come first.
  const locked = state.incoming.length > 0;
  $('#send-fields').disabled = locked;
  $('#send-locked').hidden = !locked;
}

/**
 * After an action removed or disabled the focused control: move focus to the next thing to do,
 * so keyboard and screen-reader users keep their place.
 */
function focusNextStep() {
  const target =
    $('.letter [data-action="accept"]', letters) ??
    (!form.hidden && !$('#send-fields').disabled ? codeInput : null) ??
    ($('#outgoing').hidden ? null : $('#cancel-outgoing')) ??
    $('#send-title');
  target.focus();
}

function showBanner(message) {
  $('#pair-banner-text').textContent = message;
  $('#pair-banner').hidden = false;
}

function hideBanner() {
  $('#pair-banner').hidden = true;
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

/** A request that failed because the situation changed (409, 429…): say why, then show what is true now. */
async function showProblem(error) {
  if (redirectIfSignedOut(error)) return;
  showBanner(error.message);
  if (await refresh()) focusNextStep();
}

// ---------------------------------------------------------------- my code

attachInviteCopy(invite, () => state.code.pairCode);

$('#change-code').addEventListener('click', async () => {
  const confirmed = await confirmDialog({
    title: 'Đổi mã mới?',
    message: 'Mã đang dùng sẽ hết hiệu lực ngay.',
    confirmLabel: 'Đổi mã',
    confirmIcon: 'i-refresh',
  });
  if (!confirmed) return;
  await act(async () => {
    setCodeBusy();
    try {
      state.code = await api('POST', '/api/users/me/pair-code');
      toast('Đã đổi mã mới.');
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      toast(error.message, { type: 'error' }); // PAIR_CODE_CHANGE_DAILY_LIMIT (BR-PC-3)
    }
    renderCode();
    ($('#change-code').disabled ? $('#copy-code') : $('#change-code')).focus();
  });
});

acceptSwitch.addEventListener('change', async () => {
  const wanted = acceptSwitch.checked;
  acceptSwitch.disabled = true;
  try {
    const me = await api('PATCH', '/api/users/me', { acceptPairRequests: wanted });
    acceptSwitch.checked = me.acceptPairRequests;
    toast(me.acceptPairRequests ? 'Đã bật nhận lời mời ghép đôi.' : 'Đã tắt nhận lời mời ghép đôi.');
  } catch (error) {
    acceptSwitch.checked = !wanted;
    if (redirectIfSignedOut(error)) return;
    toast(error.message, { type: 'error' });
  } finally {
    acceptSwitch.disabled = false;
  }
  acceptSwitch.focus();
});

// ---------------------------------------------------------------- sending

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  clearFieldErrors(form);
  hideBanner();
  let situationChanged = false;
  await act(async () => {
    try {
      const sent = await withBusy($('#send-submit'), 'Đang gửi', () =>
        api('POST', '/api/pair-requests', { pairCode: entry.getCode() }),
      );
      entry.clear();
      state.outgoing = sent;
      renderSend();
      toast(`Đã gửi lời mời tới ${sent.counterpart.displayName}.`);
      $('#cancel-outgoing').focus();
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      if (error instanceof ApiError && error.code === 'PAIR_REQUEST_REJECTED') {
        // BR-PR-5: one message for every reason; it is about the code, so it goes under the code.
        showFieldErrors(form, new ApiError(error.status, error.code, error.message, { pairCode: error.message }));
      } else if (error instanceof ApiError && error.fields) {
        for (const message of showFieldErrors(form, error)) toast(message, { type: 'error' });
      } else {
        showBanner(error.message); // BR-PR-1/2/3 (409), daily limit (429)
        situationChanged = true;
      }
    }
  });
  if (situationChanged && (await refresh())) focusNextStep();
});

$('#cancel-outgoing').addEventListener('click', async () => {
  hideBanner();
  await act(async () => {
    try {
      await withBusy($('#cancel-outgoing'), 'Đang hủy', () => api('POST', `/api/pair-requests/${state.outgoing.id}/cancel`));
      state.outgoing = null;
      renderSend();
      toast('Đã hủy lời mời.');
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      showBanner(error.message);
    }
  });
  if (await refresh()) focusNextStep();
});

// ---------------------------------------------------------------- answering

async function acceptOne(request, button) {
  const name = request.counterpart.displayName;
  const confirmed = await confirmDialog({
    title: `Ghép đôi với ${name}?`,
    message: 'Các lời mời khác của hai bạn sẽ tự hủy.',
    confirmLabel: 'Ghép đôi',
    confirmIcon: 'i-link',
  });
  if (!confirmed) return;
  hideBanner();
  // No other answer while this one is on its way.
  letters.inert = true;
  $('#decline-all').disabled = true;
  let paired = false;
  await act(async () => {
    try {
      await withBusy(button, 'Đang ghép đôi', () => api('POST', `/api/pair-requests/${request.id}/accept`));
      paired = true;
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      showBanner(error.message); // no longer pending, or someone is already paired (BR-PR-11)
    }
  });
  if (paired) {
    goHome(true);
    return;
  }
  letters.inert = false;
  $('#decline-all').disabled = false;
  if (await refresh()) focusNextStep();
}

async function declineOne(request, node, button) {
  hideBanner();
  let declined = false;
  await act(async () => {
    try {
      await withBusy(button, 'Đang từ chối', () => api('POST', `/api/pair-requests/${request.id}/decline`));
      declined = true;
      state.incoming = state.incoming.filter((r) => r.id !== request.id);
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      showBanner(error.message);
    }
  });
  if (!declined) {
    if (await refresh()) focusNextStep();
    return;
  }
  toast(`Đã từ chối lời mời của ${request.counterpart.displayName}.`);
  slideOut(node, () => {
    renderIncoming({ announce: false });
    renderSend();
    focusNextStep();
  });
}

function slideOut(node, done) {
  let finished = false;
  const finish = () => {
    if (finished) return;
    finished = true;
    node.remove();
    done();
  };
  node.classList.add('letter--leaving');
  node.addEventListener('animationend', finish, { once: true });
  setTimeout(finish, LEAVE_FALLBACK_MS);
}

$('#decline-all').addEventListener('click', async () => {
  const button = $('#decline-all');
  hideBanner();
  // The server declines every live invitation, so first show the ones that arrived since the last
  // refresh: the count in the dialog is then what will be declined (each sender waits, BR-PR-12).
  const stillHere = await withBusy(button, 'Đang tải', refresh);
  if (!stillHere || state.incoming.length === 0) return;
  const confirmed = await confirmDialog({
    title: `Từ chối ${state.incoming.length} thư mời?`,
    message: 'Không hoàn tác được.',
    confirmLabel: 'Từ chối tất cả',
    danger: true,
  });
  if (!confirmed) return;
  letters.inert = true;
  await act(async () => {
    try {
      const result = await withBusy(button, 'Đang từ chối', () => api('POST', '/api/pair-requests/decline-all'));
      toast(`Đã từ chối ${result.declinedCount} thư mời.`);
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      showBanner(error.message);
    }
  });
  letters.inert = false;
  if (await refresh()) focusNextStep();
});
