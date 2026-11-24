// Home page (index.html). Visitors see the welcome page; signed-in users their home page:
// - not paired yet: a "Ghép đôi" summary (own code with a copy button, how many invitations are
//   waiting, who the caller's own invitation is waiting on) leading to pairing/pair.html;
// - paired: the couple seal (both names, "Ngày thứ N"), with its one-time animation right after
//   the pairing page formed the couple.
// The feature summaries come with later slices.

import { mountShell } from '/js/shell.js';
import { api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { formatLocalDate, formatPairCode } from '/js/format.js';
import { attachInviteCopy } from '/js/invite-card.js';
import { JUST_PAIRED_KEY, getCurrentCouple, getCurrentUser, redirectIfSignedOut } from '/js/session.js';

const main = $('#main');

try {
  const me = await getCurrentUser();
  if (me) showHome(me, await loadHome());
  else showWelcome();
} catch (error) {
  // The session can end between the two calls (401): go to the login page instead of an error.
  if (!redirectIfSignedOut(error)) showLoadError(error);
}

/** The couple, or (not paired) the own code and the invitations waiting for an answer. */
async function loadHome() {
  const couple = await getCurrentCouple();
  if (couple) return { couple };
  const [code, incoming, outgoing] = await Promise.all([
    api('GET', '/api/users/me/pair-code'),
    api('GET', '/api/pair-requests?direction=incoming'),
    api('GET', '/api/pair-requests?direction=outgoing'),
  ]);
  return { code, incoming, outgoing: outgoing.items[0] ?? null };
}

function showWelcome() {
  mountShell({ variant: 'auth' });
  $('#welcome').hidden = false;
  main.removeAttribute('aria-busy');
}

function showHome(me, { couple, code, incoming, outgoing }) {
  // No feature navigation yet: the first feature page comes with slice 4 (SPEC §8).
  mountShell({ variant: 'app', active: 'home', nav: false, bell: false, user: me });
  $('#greeting').textContent = `Chào ${me.displayName},`;
  if (couple) showCouple(me, couple);
  else showPairSummary(code, incoming, outgoing);
  $('#dashboard').hidden = false;
  main.removeAttribute('aria-busy');
}

function showCouple(me, couple) {
  const seal = el(
    'div',
    { class: 'couple-seal' },
    el(
      'p',
      { class: 'couple-seal__names' },
      el('span', { class: 'couple-seal__name', text: me.displayName }),
      el('span', { class: 'couple-seal__ribbon', 'aria-hidden': 'true' }),
      icon('couple', { className: 'couple-seal__emblem' }),
      el('span', { class: 'visually-hidden', text: 'và' }),
      el('span', { class: 'couple-seal__ribbon', 'aria-hidden': 'true' }),
      el('span', { class: 'couple-seal__name', text: couple.partner.displayName }),
    ),
    el('p', { class: 'couple-seal__day', text: `Ngày thứ ${couple.dayNumber}` }),
    el('p', { class: 'couple-seal__since', text: `từ ${formatLocalDate(couple.startedOn)}` }),
  );
  if (takeJustPairedFlag()) seal.classList.add('couple-seal--just-paired');
  $('#couple').replaceChildren(seal);
  $('#couple').hidden = false;
}

/** True once, right after the pairing page formed the couple. */
function takeJustPairedFlag() {
  try {
    const set = sessionStorage.getItem(JUST_PAIRED_KEY) === '1';
    sessionStorage.removeItem(JUST_PAIRED_KEY);
    return set;
  } catch {
    return false;
  }
}

function showPairSummary(code, incoming, outgoing) {
  const card = el(
    'div',
    { class: 'invite-card invite-card--compact' },
    el(
      'div',
      { class: 'invite-card__ticket' },
      el(
        'p',
        { class: 'invite-card__code' },
        el('span', { class: 'visually-hidden', text: `Mã ghép đôi của bạn: ${formatPairCode(code.pairCode)}` }),
        el('span', { class: 'invite-card__half', 'aria-hidden': 'true', text: code.pairCode.slice(0, 4) }),
        el('span', { class: 'invite-card__perforation', 'aria-hidden': 'true' }),
        el('span', { class: 'invite-card__half', 'aria-hidden': 'true', text: code.pairCode.slice(4) }),
      ),
    ),
    el(
      'div',
      { class: 'invite-card__footer' },
      el('button', { type: 'button', class: 'btn btn--icon invite-card__copy', 'aria-label': 'Sao chép mã' }, icon('i-copy')),
    ),
    el('p', { class: 'visually-hidden', role: 'status' }),
  );
  attachInviteCopy(card, () => code.pairCode);

  const waiting = incoming.items.length;
  const badge =
    waiting > 0 &&
    el('span', { class: 'badge' }, icon('i-envelope', { size: 'sm' }), `${waiting}${incoming.hasMore ? '+' : ''} thư mời`);
  const pending =
    outgoing &&
    el('span', { class: 'badge badge--muted' }, icon('i-send', { size: 'sm' }), `Đang chờ ${outgoing.counterpart.displayName} trả lời`);
  $('#pair-summary-body').replaceChildren(card, badge || '', pending || '');
  $('#pair-summary').hidden = false;
}

function showLoadError(error) {
  mountShell({ variant: 'auth' });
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
