// Home page (index.html). Visitors see the welcome page (the two links write themselves in,
// petals keep falling); signed-in users their home page:
// - not paired yet: a "Ghép đôi" summary (own code with a copy button, how many invitations are
//   waiting, who the caller's own invitation is waiting on) leading to pairing/pair.html;
// - paired: the couple seal (both names, "Ngày thứ N"), with its one-time animation right after
//   the pairing page formed the couple, and each person's Status as a thought cloud above their
//   name (SPEC §5.4, js/postscript.js), then a "Nhật ký" summary with the three newest pages
//   (§5.3, compact js/diary-entry.js cards that open in full, with Lưu for the partner's) and
//   "Xem tất cả", then a "Sự kiện" summary with the
//   caller's two nearest milestones (§5.2, js/event-card.js), then a "Bí mật" summary: the caller's
//   star wallet as a small stamp, how many stars are left to give today and the latest gift received,
//   which opens as a letter (§5.5, js/star-gift.js), and the partner's newest sealed Secret when one
//   waits to be opened (§5.6, js/secret-card.js). The page refreshes itself every 30 s
//   while visible, and once more right when a Status expires, so the cloud evaporates on time.
// - paired but PAUSED (SPEC §5.7): the seal's ribbons loosen and its ink fades, and a banner under it
//   says who pressed "Chia tay" and how long is left to go back, counted from the server's
//   remainingMs, with "Khôi phục" for the one who pressed it (BR-BR-3). When the time is up the page
//   reloads: the server records the end (late ENDED) and the page shows the Kỷ niệm. A refresh that
//   finds the couple paused or restored by the partner updates the whole page in place.
// - not paired yet, with archives: under the pairing summary a "Kỷ niệm" summary with the latest
//   archive (js/keepsake.js) and "Xem tất cả".

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { formatLocalDate, formatPairCode, formatRemaining } from '/js/format.js';
import { withBusy } from '/js/form.js';
import { attachInviteCopy } from '/js/invite-card.js';
import { keepsake } from '/js/keepsake.js';
import { mountEntry } from '/js/diary-entry.js';
import { eventMilestone } from '/js/event-card.js';
import { secretEnvelope } from '/js/secret-card.js';
import { giftRow, openGiftLetter } from '/js/star-gift.js';
import { mountPostscript } from '/js/postscript.js';
import { mountFallingPetals } from '/js/falling-petals.js';
import { everyWhileVisible } from '/js/refresh.js';
import { JUST_PAIRED_KEY, getCurrentCouple, getCurrentUser, redirectIfSignedOut } from '/js/session.js';
import { toast } from '/js/toast.js';
import { typeIn } from '/js/type-in.js';

// Everything the module body uses is declared before the top-level await below: a `let`/`const`
// further down would still be uninitialised while that await's continuation runs.
const main = $('#main');
// Shown when this page itself fails (not the server): same wording as api.js without a server message.
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const REFRESH_MS = 30_000;
/** How many diary pages the home summary shows (DESIGN-SYSTEM §7: a summary, not the whole list). */
const DIARY_SUMMARY_SIZE = 3;
/** Ask the server again this long after a Status's expiresAt, so it is surely gone (BR-ST-2). */
const EXPIRY_MARGIN_MS = 500;
let shellMounted = false;

/** How many events the home summary shows: the nearest next milestones (BR-EV-10). */
const EVENT_SUMMARY_SIZE = 2;
const events = { loaded: false, refreshing: false, skeleton: $('#event-summary-body')?.firstElementChild };

/** The star summary (slice 7): loaded once, then refreshed with the rest. */
const stars = { loaded: false, refreshing: false, me: '', skeleton: $('#star-summary-body')?.firstElementChild };

/** The diary summary: cards on screen by entry id, and whether the first load went through. */
// `version` moves on around each save, so a refresh that read the list before it is thrown away.
const diary = { cards: new Map(), loaded: false, refreshing: false, version: 0, skeleton: $('#diary-summary-body')?.firstElementChild };

/** The paired home page: the seal's parts, both clouds and what the server said last. */
const paired = {
  couple: null,
  persons: [], // [mine, partner] .couple-seal__person
  slots: [], // [mine, partner] element in each person holding the cloud (or its placeholder)
  mine: null, // mountPostscript() handles
  partner: null,
  latest: null, // {mine, partner, now}: what the clouds show now
  day: null,
  since: null,
  seal: null,
  banner: null, // the breakup banner while PAUSED
  bannerOf: null, // who pressed "Chia tay" for the banner on screen: 'me' | 'partner'
  deadline: 0, // performance.now() when the time to go back runs out
  countdown: null, // interval of the banner's countdown
};

// A background refresh must not overwrite what saving or deleting just changed: it may have read
// the board before that action committed. `version` moves on at the start and end of every action;
// a refresh that saw it move, or ran while an action was pending, throws its result away.
let version = 0;
let pending = 0;
let refreshing = false;
let expiryTimer = null;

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
  const [code, incoming, outgoing, archives] = await Promise.all([
    api('GET', '/api/users/me/pair-code'),
    api('GET', '/api/pair-requests?direction=incoming'),
    api('GET', '/api/pair-requests?direction=outgoing'),
    // Not loading them only leaves the "Kỷ niệm" summary out.
    api('GET', '/api/archives').catch((error) => {
      console.error(error);
      return null;
    }),
  ]);
  return { code, incoming, outgoing: outgoing.items[0] ?? null, archives };
}

/** The page shell once only: an error after showHome() must not add a second header. */
function mount(options) {
  if (shellMounted) return;
  shellMounted = true;
  mountShell(options);
}

function showWelcome() {
  mount({ variant: 'auth' });
  // Split before showing, so the links never flash in whole before writing themselves in.
  typeIn([...document.querySelectorAll('.welcome-link')]);
  $('#welcome').hidden = false;
  mountFallingPetals($('#petal-fall'));
  main.removeAttribute('aria-busy');
}

function showHome(me, { couple, code, incoming, outgoing, archives }) {
  // Feature pages need a couple (SPEC §8); the bell shows either way (BR-NT-5).
  mount({ variant: 'app', active: 'home', nav: Boolean(couple), user: me });
  $('#greeting').textContent = `Chào ${me.displayName},`;
  stars.me = me.displayName;
  if (couple) showCouple(me, couple);
  else {
    showPairSummary(code, incoming, outgoing);
    showArchiveSummary(archives);
  }
  $('#dashboard').hidden = false;
  main.removeAttribute('aria-busy');
}

// ---------- Paired: the couple seal with both thought clouds ----------

function signature(...parts) {
  return el('p', { class: 'couple-seal__signature' }, ...parts);
}

function nameTag(text) {
  return el('span', { class: 'couple-seal__name', text });
}

function ribbon() {
  return el('span', { class: 'couple-seal__ribbon', 'aria-hidden': 'true' });
}

function showCouple(me, couple) {
  paired.couple = couple;
  paired.persons = [
    el('div', { class: 'couple-seal__person' }, signature(nameTag(me.displayName), ribbon())),
    el('div', { class: 'couple-seal__person' }, signature(ribbon(), nameTag(couple.partner.displayName))),
  ];
  paired.day = el('p', { class: 'couple-seal__day', text: `Ngày thứ ${couple.dayNumber}` });
  paired.since = el('p', { class: 'couple-seal__since', text: `từ ${formatLocalDate(couple.startedOn)}` });
  const seal = el(
    'div',
    { class: 'couple-seal' },
    el(
      'div',
      { class: 'couple-seal__names' },
      paired.persons[0],
      icon('couple', { className: 'couple-seal__emblem' }),
      el('span', { class: 'visually-hidden', text: 'và' }),
      paired.persons[1],
      el('div', { class: 'couple-seal__count' }, paired.day, paired.since),
    ),
  );
  if (takeJustPairedFlag()) seal.classList.add('couple-seal--just-paired');
  paired.seal = seal;
  $('#couple').replaceChildren(seal);
  $('#couple').hidden = false;
  showBreakup(couple);
  loadStatuses();
  loadDiary();
  loadEvents();
  loadStars();
}

/** Pale clouds with skeleton lines while the statuses load; the seal itself is already there. */
function showCloudPlaceholders() {
  paired.slots = paired.persons.map((person) => {
    const slot = el(
      'div',
      { class: 'postscript postscript--empty postscript--loading', 'aria-busy': 'true' },
      el(
        'div',
        { class: 'postscript__cloud' },
        icon('thought-cloud', { className: 'postscript__art' }),
        el(
          'span',
          { class: 'postscript__body' },
          el('span', { class: 'skeleton skeleton--line' }),
          el('span', { class: 'skeleton skeleton--line' }),
          el('span', { class: 'visually-hidden', text: 'Đang tải trạng thái' }),
        ),
      ),
    );
    person.append(slot);
    return slot;
  });
}

async function loadStatuses() {
  showCloudPlaceholders();
  try {
    const statuses = await api('GET', '/api/statuses');
    mountClouds(statuses);
    everyWhileVisible(refresh, REFRESH_MS);
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showStatusError(error);
  }
}

function mountClouds(statuses) {
  const [mineSlot, partnerSlot] = paired.slots.map((placeholder) => {
    const slot = el('div');
    placeholder.replaceWith(slot);
    return slot;
  });
  paired.slots = [mineSlot, partnerSlot];
  paired.mine = mountPostscript(mineSlot, {
    mine: true,
    status: statuses.mine,
    now: statuses.now,
    locked: paired.couple.status === 'PAUSED',
    onSave: saveStatus,
    onClear: clearStatus,
    onError: showActionError,
  });
  paired.partner = mountPostscript(partnerSlot, {
    name: paired.couple.partner.displayName,
    status: statuses.partner,
    now: statuses.now,
  });
  paired.latest = statuses;
  scheduleExpiryRefresh();
}

/** Loading the statuses failed: one error in the clouds' place; the seal stays. */
function showStatusError(error) {
  paired.slots.forEach((slot) => slot.remove());
  paired.slots = [];
  const errorState = el(
    'div',
    { class: 'error-state couple-seal__error', role: 'alert' },
    icon('i-alert', { className: 'error-state__icon' }),
    el('p', { text: messageOf(error) }),
    el(
      'button',
      {
        type: 'button',
        class: 'btn btn--secondary',
        onClick: () => {
          errorState.remove();
          loadStatuses();
        },
      },
      icon('i-refresh'),
      'Thử lại',
    ),
  );
  paired.persons[0].after(errorState);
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

async function saveStatus(content) {
  const saved = await act(() => api('PUT', '/api/statuses/me', { content }));
  paired.latest = { ...paired.latest, mine: saved, now: saved.setAt };
  scheduleExpiryRefresh();
  return saved;
}

async function clearStatus() {
  await act(() => api('DELETE', '/api/statuses/me'));
  paired.latest = { ...paired.latest, mine: null };
  scheduleExpiryRefresh();
}

/** Saving or deleting failed for a reason not tied to the field: say what the server said. */
function showActionError(error) {
  if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
  // Not only ApiError: js/postscript.js passes field messages it could not place as plain Errors.
  toast(error?.message || UNEXPECTED_ERROR, { type: 'error' });
  // The couple was paused meanwhile (BR-BR-2): the own cloud becomes read-only, then the page asks
  // who pressed "Chia tay" and how long is left.
  if (error instanceof ApiError && error.code === 'COUPLE_PAUSED') {
    paired.couple = { ...paired.couple, status: 'PAUSED' };
    paired.mine.lock(true);
    refresh();
  }
}

/** Show what is true now: the day count, paused or not, both clouds. */
async function refresh() {
  if (refreshing) return;
  refreshing = true;
  const startedAt = version;
  try {
    const [couple, statuses] = await Promise.all([getCurrentCouple(), api('GET', '/api/statuses')]);
    if (!couple) return location.reload();
    if (version !== startedAt || pending > 0) return;
    applyCouple(couple);
    paired.mine.update(statuses.mine, statuses.now);
    paired.partner.update(statuses.partner, statuses.now);
    paired.latest = statuses;
    scheduleExpiryRefresh();
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    refreshing = false;
  }
}

/**
 * Show the couple as the server sees it now. Paused or restored since the last look (by the partner,
 * or "Khôi phục" here): the seal, the banner, the own cloud and the summaries follow.
 */
function applyCouple(couple) {
  const before = paired.couple?.status;
  paired.couple = couple;
  setText(paired.day, `Ngày thứ ${couple.dayNumber}`);
  setText(paired.since, `từ ${formatLocalDate(couple.startedOn)}`);
  showBreakup(couple);
  paired.mine?.lock(couple.status === 'PAUSED');
  if (before === couple.status) return;
  // What can be done changed: the summaries show (or drop) their buttons and countdowns.
  if (diary.loaded) refreshDiary();
  if (events.loaded) refreshEvents();
  if (stars.loaded) refreshStars();
}

// ---------- Paired, PAUSED: the breakup banner ----------

/**
 * Under the seal while PAUSED: who pressed "Chia tay", how long is left to go back and, for that
 * person, "Khôi phục". Rebuilt only when who pressed it changes, so its button keeps the focus; a
 * refresh only moves the deadline.
 */
function showBreakup(couple) {
  const paused = couple.status === 'PAUSED';
  paired.seal?.classList.toggle('couple-seal--paused', paused);
  if (!paused) {
    clearInterval(paired.countdown);
    paired.banner?.remove();
    paired.banner = null;
    paired.bannerOf = null;
    return;
  }
  const { initiatedByMe, remainingMs } = couple.breakup;
  paired.deadline = performance.now() + remainingMs;
  const by = initiatedByMe ? 'me' : 'partner';
  if (paired.banner && paired.bannerOf === by) return;
  const partner = couple.partner.displayName;
  const line = el('span', { role: 'timer' });
  const banner = el(
    'div',
    { class: 'banner' },
    icon('i-pause', { className: 'banner__icon' }),
    el('div', { class: 'banner__body' }, el('span', { class: 'banner__title', text: initiatedByMe ? 'Bạn đã bấm chia tay.' : `${partner} đã bấm chia tay.` }), line),
    initiatedByMe
      ? el('button', { type: 'button', class: 'btn btn--primary', onClick: (event) => restoreCouple(event.currentTarget) }, icon('i-restore'), 'Khôi phục')
      : null,
  );
  paired.banner?.remove();
  paired.banner = banner;
  paired.bannerOf = by;
  paired.seal.after(banner);
  clearInterval(paired.countdown);
  const tick = () => {
    const left = paired.deadline - performance.now();
    if (left <= 0) {
      clearInterval(paired.countdown);
      location.reload(); // the couple has ended: the server records it and the page shows the Kỷ niệm
      return;
    }
    const remaining = formatRemaining(left);
    setText(line, initiatedByMe ? `Còn ${remaining} để bạn quay lại.` : `${partner} còn ${remaining} để quay lại.`);
  };
  tick();
  paired.countdown = setInterval(tick, 1000);
}

/** BR-BR-3: back together; the banner goes, the page unlocks. */
async function restoreCouple(button) {
  try {
    const result = await act(() => withBusy(button, 'Đang khôi phục', () => api('POST', '/api/couples/current/restore')));
    applyCouple({ ...paired.couple, status: result.status, breakup: result.breakup });
    $('#couple').focus(); // the button is gone with the banner
    toast('Đã khôi phục, hai bạn lại bên nhau.');
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    toast(messageOf(error), { type: 'error' });
    refresh(); // e.g. the time ran out (RESTORE_WINDOW_CLOSED): show what is true now
  }
}

/** One refresh right after the next Status on screen expires (times from the server's clock). */
function scheduleExpiryRefresh() {
  clearTimeout(expiryTimer);
  const { mine, partner, now } = paired.latest;
  const left = [mine, partner].filter(Boolean).map((status) => Date.parse(status.expiresAt) - Date.parse(now));
  if (left.length === 0) return;
  expiryTimer = setTimeout(refresh, Math.max(0, Math.min(...left)) + EXPIRY_MARGIN_MS);
}

/** The couple ended while the page was open: start again from the not-paired home page. */
function reloadIfUnpaired(error) {
  if (!(error instanceof ApiError) || error.code !== 'NOT_IN_COUPLE') return false;
  location.reload();
  return true;
}

function setText(element, text) {
  if (element.textContent !== text) element.textContent = text;
}

function messageOf(error) {
  return error instanceof ApiError ? error.message : UNEXPECTED_ERROR;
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

// ---------- Paired: the diary summary ----------

/** The newest pages (own EDITABLE ones included, with their countdown), refreshed every 30 s. */
async function loadDiary() {
  $('#diary-summary').hidden = false;
  const body = $('#diary-summary-body');
  body.setAttribute('aria-busy', 'true');
  if (diary.skeleton) body.replaceChildren(diary.skeleton);
  try {
    showDiary(await api('GET', '/api/diary-entries'), performance.now());
    if (!diary.loaded) everyWhileVisible(refreshDiary, REFRESH_MS);
    diary.loaded = true;
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showDiaryError(error);
  } finally {
    body.removeAttribute('aria-busy');
  }
}

async function refreshDiary() {
  if (diary.refreshing) return;
  diary.refreshing = true;
  const startedAt = diary.version;
  try {
    const page = await api('GET', '/api/diary-entries');
    if (diary.version !== startedAt) return;
    showDiary(page, performance.now(), { arriving: true });
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    diary.refreshing = false;
  }
}

/**
 * Show the first DIARY_SUMMARY_SIZE pages of the timeline, keeping the cards already on screen (their
 * countdowns keep running) and writing in the partner's new ones when `arriving`.
 */
function showDiary(page, receivedAt, { arriving = false } = {}) {
  const body = $('#diary-summary-body');
  const entries = page.items.slice(0, DIARY_SUMMARY_SIZE);
  $('#diary-more').hidden = entries.length === 0;
  if (entries.length === 0) {
    diary.cards.clear();
    body.replaceChildren(
      el('a', { class: 'btn btn--secondary', href: '/diary/diary.html#composer-content' }, icon('i-quill'), 'Viết trang đầu tiên'),
    );
    return;
  }
  const cards = new Map();
  // PAUSED: an own EDITABLE page shows no "còn 3:42 để sửa" (nothing can be edited).
  const locked = paired.couple?.status === 'PAUSED';
  const items = entries.map((entry) => {
    let card = diary.cards.get(entry.id);
    if (card) {
      card.lock(locked);
      card.update(entry, undefined, receivedAt);
    } else {
      card = mountEntry(entry, {
        compact: true,
        locked,
        receivedAt,
        arriving: arriving && !entry.mine,
        onToggleSave: toggleDiarySave,
        onError: showDiaryActionError,
      });
    }
    cards.set(entry.id, card);
    return card.node.parentElement ?? el('li', {}, card.node);
  });
  diary.cards = cards;
  let list = $('.timeline', body);
  if (!list) {
    list = el('ol', { class: 'timeline timeline--compact', 'aria-label': 'Nhật ký gần đây' });
    body.replaceChildren(list);
  }
  // Same nodes in the new order: cards that stay keep their state, the rest drop out.
  items.forEach((item, index) => {
    if (list.children[index] !== item) list.insertBefore(item, list.children[index] ?? null);
  });
  while (list.children.length > items.length) list.lastElementChild.remove();
}

/** Lưu / bỏ lưu the partner's page from the reader (BR-DI-4, BR-SV-2): resolves with savedItemId. */
async function toggleDiarySave(entry, save) {
  diary.version++;
  try {
    if (save) return (await api('POST', '/api/saved-items', { sourceType: 'DIARY_ENTRY', sourceId: entry.id })).id;
    await api('DELETE', `/api/saved-items/${entry.savedItemId}`);
    return null;
  } finally {
    diary.version++;
  }
}

/** Saving a page failed: say what the server said; a page gone or already saved shows the truth. */
function showDiaryActionError(error) {
  if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
  toast(error?.message || UNEXPECTED_ERROR, { type: 'error' });
  if (error instanceof ApiError && (error.status === 404 || error.status === 409)) refreshDiary();
}

function showDiaryError(error) {
  diary.cards.clear();
  $('#diary-summary-body').replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: loadDiary }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}

// ---------- Paired: the events summary ----------

/** The caller's nearest milestones; reloaded every 30 s while visible (the counts change at midnight). */
async function loadEvents() {
  $('#event-summary').hidden = false;
  const body = $('#event-summary-body');
  body.setAttribute('aria-busy', 'true');
  if (events.skeleton) body.replaceChildren(events.skeleton);
  try {
    showEvents(await api('GET', '/api/events'));
    if (!events.loaded) everyWhileVisible(refreshEvents, REFRESH_MS);
    events.loaded = true;
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showEventsError(error);
  } finally {
    body.removeAttribute('aria-busy');
  }
}

async function refreshEvents() {
  if (events.refreshing) return;
  events.refreshing = true;
  try {
    showEvents(await api('GET', '/api/events'));
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    events.refreshing = false;
  }
}

/**
 * The first EVENT_SUMMARY_SIZE events (the list is nearest milestone first). None: an invitation to add
 * one, or while PAUSED (nothing can be added, BR-BR-2) just a line saying so.
 */
function showEvents(page) {
  const items = page.items.slice(0, EVENT_SUMMARY_SIZE);
  $('#event-more').hidden = items.length === 0;
  const invitation =
    paired.couple?.status === 'PAUSED'
      ? el('p', { class: 'text-muted', text: 'Chưa có ngày nào được đánh dấu.' })
      : el('a', { class: 'btn btn--secondary', href: '/event/events.html#add' }, icon('i-plus'), 'Thêm ngày đáng nhớ');
  $('#event-summary-body').replaceChildren(
    items.length === 0
      ? invitation
      : el(
          'ul',
          { class: 'event-list', 'aria-label': 'Mốc sắp tới' },
          items.map((event) => el('li', {}, eventMilestone(event))),
        ),
  );
}

function showEventsError(error) {
  $('#event-summary-body').replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: loadEvents }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}

// ---------- Paired: the star summary ----------

/** Own wallet (BR-SG-7) and the newest gift received (BR-SG-5); reloaded every 30 s while visible. */
async function loadStars() {
  $('#star-summary').hidden = false;
  const body = $('#star-summary-body');
  body.setAttribute('aria-busy', 'true');
  if (stars.skeleton) body.replaceChildren(stars.skeleton);
  try {
    showStars(...(await fetchStars()));
    if (!stars.loaded) everyWhileVisible(refreshStars, REFRESH_MS);
    stars.loaded = true;
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showStarsError(error);
  } finally {
    body.removeAttribute('aria-busy');
  }
}

function fetchStars() {
  return Promise.all([
    api('GET', '/api/star-wallets/me'),
    api('GET', '/api/star-gifts?direction=received'),
    // The partner's Secrets, newest sealed first: is one waiting to be opened? (BR-SC-15). Not loading
    // them only leaves that line out.
    api('GET', '/api/secrets?author=partner').catch(() => null),
  ]);
}

async function refreshStars() {
  if (stars.refreshing) return;
  stars.refreshing = true;
  try {
    showStars(...(await fetchStars()));
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    stars.refreshing = false;
  }
}

/**
 * Small stamp with the balance; beside it how many stars are left today and the latest gift received.
 * Nothing received yet: an invitation to give, unless PAUSED or nothing is left today.
 */
function showStars(wallet, received, partnerSecrets) {
  const partner = paired.couple.partner.displayName;
  const latest = received.items[0];
  // While PAUSED nothing can be opened (BR-BR-2): no "đang chờ bạn mở".
  const waiting = paired.couple.status !== 'PAUSED' && partnerSecrets?.items.find((secret) => secret.status === 'SEALED');
  const canGive = paired.couple.status !== 'PAUSED' && wallet.remainingToday > 0;
  const side = el(
    'div',
    { class: 'star-summary__side stack stack--sm' },
    el('p', { class: 'text-sm text-muted', text: `Hôm nay còn tặng được ${wallet.remainingToday} sao` }),
    latest
      ? [
          el('p', { class: 'text-sm text-muted', text: 'Lần nhận gần nhất' }),
          giftRow(latest, { onOpen: (gift) => openGiftLetter(gift, { me: stars.me, partner }) }),
        ]
      : canGive &&
          el(
            'div',
            { class: 'cluster' },
            el('a', { class: 'btn btn--secondary', href: '/secret/secret.html#give' }, icon('star'), `Tặng sao cho ${partner}`),
          ),
    waiting &&
      el(
        'a',
        { class: 'secret-waiting', href: '/secret/secret.html' },
        // The envelope is only a picture here: the link's words say it all.
        Object.assign(secretEnvelope(waiting), { ariaHidden: 'true' }),
        el('span', { text: `${partner} có Bí mật đang chờ bạn mở` }),
      ),
  );
  $('#star-summary-body').replaceChildren(el('div', { class: 'star-summary' }, smallStamp(wallet.balance), side));
}

function smallStamp(balance) {
  return el(
    'div',
    { class: 'stamp stamp--sm', role: 'img', 'aria-label': `${balance} sao trong ví` },
    el(
      'div',
      { class: 'stamp__inner' },
      icon('sprig', { className: 'stamp__sprig' }),
      el('span', { class: 'stamp__value', 'aria-hidden': 'true', text: String(balance) }),
      icon('star', { className: 'stamp__icon' }),
    ),
  );
}

function showStarsError(error) {
  $('#star-summary-body').replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: loadStars }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}

// ---------- Not paired yet: the pairing summary ----------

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
  const waitingOn =
    outgoing &&
    el('span', { class: 'badge badge--muted' }, icon('i-send', { size: 'sm' }), `Đang chờ ${outgoing.counterpart.displayName} trả lời`);
  $('#pair-summary-body').replaceChildren(card, badge || '', waitingOn || '');
  $('#pair-summary').hidden = false;
}

// ---------- Not paired yet: the Kỷ niệm summary ----------

/** The latest archive as a bundle of letters; nothing when there is none (BR-BR-7). */
function showArchiveSummary(page) {
  const latest = page?.items[0];
  if (!latest) return;
  $('#archive-summary-body').replaceChildren(el('li', {}, keepsake(latest)));
  $('#archive-summary').hidden = false;
}

function showLoadError(error) {
  mount({ variant: 'auth' });
  main.removeAttribute('aria-busy');
  main.replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: () => location.reload() }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}
