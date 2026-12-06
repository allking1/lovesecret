// "Bí mật" page (secret/secret.html), SPEC §5.5 star gifting and §5.6 Secrets (secret/secrets.js).
// - Wallet as a stamp: own balance only (BR-SG-7), with every star received under it.
// - Give: stepper from 1 to what is left today (BR-SG-2, the number comes from the server), required
//   message (BR-SG-1). The button says what happens ("Tặng 3 sao"); with nothing left today the form is
//   locked and the button says why. A refusal (429) is shown under the number of stars.
// - History in two tabs, Nhận được / Đã tặng (BR-SG-5, BR-SG-7), newest first, 20 per page with
//   "Xem thêm". A row opens the gift as a letter in a modal (js/star-gift.js).
// - PAUSED (BR-BR-2): banner, form locked, wallet and history still shown.
// - "Left today" resets at midnight (Asia/Ho_Chi_Minh) and the partner may give meanwhile, so the wallet
//   and the newest gifts reload every minute while the tab is visible.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, $$, el, icon } from '/js/dom.js';
import { attachCounters, clearFieldErrors, showFieldErrors, withBusy } from '/js/form.js';
import { everyWhileVisible } from '/js/refresh.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';
import { giftRow, openGiftLetter } from '/js/star-gift.js';
import { mountSecrets } from '/secret/secrets.js';
import { toast } from '/js/toast.js';

const REFRESH_MS = 60_000;
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const WALLET = '/api/star-wallets/me';
const GIFTS = '/api/star-gifts';

const shell = mountShell({ variant: 'app', active: 'secret', bell: false });
const main = $('#main');
const form = $('#give-form');
const giveLock = $('#give-lock');
const giveButton = $('#give-button');
const giveLabel = $('#give-label');
const amountInput = form.elements.namedItem('amount');
const amountValue = $('#amount-value');
const amountDown = $('#amount-down');
const amountUp = $('#amount-up');
const amountHint = $('#amount-hint');
const message = $('#give-message');
const region = $('#history-region');
const panel = $('#history-panel');
const loadMore = $('#load-more');
const loadMoreButton = $('#load-more-button');
const skeleton = region.firstElementChild;
const tabs = $$('[role="tab"]', $('#history-tabs'));

const names = { me: '', partner: '' };
let wallet = null;
let amount = 1;
let paused = false;
let direction = 'received';
/** The gifts on screen for the current tab: id → <li>, newest first. */
let rows = new Map();
let list = null;
let cursor = null;
let loaded = false;
/** The Secrets part (secret/secrets.js), once the couple is known. */
let secrets = null;

// A background reload must not overwrite what a gift just changed (see diary.js).
let version = 0;
let pending = 0;
let refreshing = false;

amountDown.addEventListener('click', () => setAmount(amount - 1));
amountUp.addEventListener('click', () => setAmount(amount + 1));
form.addEventListener('submit', give);
loadMoreButton.addEventListener('click', showMore);
for (const tab of tabs) {
  tab.addEventListener('click', () => selectTab(tab));
  tab.addEventListener('keydown', moveBetweenTabs);
}
attachCounters(form);

start();

async function start() {
  try {
    const me = await requireUser();
    shell.setUser(me);
    names.me = me.displayName;
    const couple = await getCurrentCouple();
    if (!couple) return location.replace('/');
    names.partner = couple.partner.displayName;
    $('#give-title').textContent = `Tặng sao cho ${names.partner}`;
    paused = couple.status === 'PAUSED';
    main.removeAttribute('aria-busy');
    const walletLoaded = loadWallet();
    secrets = mountSecrets({
      names,
      paused,
      wallet: () => wallet,
      onSpent: reloadWallet,
      onPaused: () => {
        paused = true;
        lockForm();
        setAmount(amount);
        secrets.setPaused(true);
      },
      onError: (error) => redirectIfSignedOut(error) || reloadIfUnpaired(error),
    });
    await Promise.all([walletLoaded, loadFirst()]);
    if (location.hash === '#give' && !giveLock.disabled) message.focus();
    everyWhileVisible(refresh, REFRESH_MS);
    everyWhileVisible(() => secrets.refresh(), REFRESH_MS);
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

// ---------- Wallet and the give form ----------

async function loadWallet() {
  try {
    showWallet(await api('GET', WALLET));
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    $('#wallet-total').textContent = messageOf(error);
    lockForm();
  } finally {
    $('#wallet').removeAttribute('aria-busy');
  }
}

/** BR-SG-7: own balance and total received; what is left today decides the stepper and the button. */
function showWallet(next) {
  wallet = next;
  $('#wallet-balance').textContent = String(wallet.balance);
  $('#wallet-stamp').setAttribute('aria-label', `${wallet.balance} sao trong ví`);
  $('#wallet-total').textContent = `Đã nhận ${wallet.totalReceived} sao`;
  lockForm();
  setAmount(amount);
  secrets?.walletChanged();
}

/** After a Secret was opened (stars spent) or refused for want of stars: the real balance. */
async function reloadWallet() {
  try {
    showWallet(await api('GET', WALLET));
  } catch (error) {
    if (!redirectIfSignedOut(error) && !reloadIfUnpaired(error)) console.error(error);
  }
}

/** Locked while PAUSED (BR-BR-2), or when nothing is left to give today (BR-SG-2). */
function lockForm() {
  const nothingLeft = wallet !== null && wallet.remainingToday === 0;
  giveLock.disabled = paused || wallet === null || nothingLeft;
  $('#paused-banner').hidden = !paused;
  $('#locked-note').hidden = !paused;
  amountHint.hidden = paused || nothingLeft || wallet === null;
  if (wallet) amountHint.textContent = `Hôm nay còn tặng được ${wallet.remainingToday} sao`;
}

/** Between 1 and what is left today; the button names exactly what will happen. */
function setAmount(value) {
  const max = Math.max(1, wallet?.remainingToday ?? 1);
  amount = Math.min(Math.max(1, value), max);
  amountInput.value = String(amount);
  amountValue.textContent = String(amount);
  amountDown.disabled = amount <= 1;
  amountUp.disabled = amount >= max;
  giveLabel.textContent =
    wallet && wallet.remainingToday === 0 && !paused
      ? `Hôm nay đã tặng đủ ${wallet.dailyLimit} sao`
      : `Tặng ${amount} sao`;
}

async function give(event) {
  event.preventDefault();
  if (giveLock.disabled) return;
  clearFieldErrors(form);
  const body = { amount, message: message.value };
  try {
    const gift = await act(() => withBusy(giveButton, 'Đang tặng', () => api('POST', GIFTS, body)));
    message.value = '';
    message.dispatchEvent(new Event('input')); // reset the counter
    toast(`Đã tặng ${gift.amount} sao cho ${names.partner}.`);
    if (direction === 'given') place(gift, { top: true });
    showWallet(await api('GET', WALLET));
    if (!giveLock.disabled) message.focus();
  } catch (error) {
    showGiveError(error);
  }
}

/**
 * Field errors under their field. The daily limit (429) is about the number of stars, so it goes under
 * the stepper, and the wallet reloads to show what is really left. Anything else as a toast.
 */
async function showGiveError(error) {
  if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
  if (error instanceof ApiError && error.code === 'COUPLE_PAUSED') {
    toast(error.message, { type: 'error' });
    paused = true;
    lockForm();
    setAmount(amount);
    secrets?.setPaused(true);
    return;
  }
  if (error instanceof ApiError && error.code === 'STAR_DAILY_LIMIT') {
    try {
      showWallet(await api('GET', WALLET));
    } catch {
      // keep the old numbers; the message below still says what is left
    }
    showFieldErrors(form, { fields: { amount: error.message } }, { focus: false });
    (giveLock.disabled ? amountValue : amountDown.disabled ? amountUp : amountDown).focus?.();
    return;
  }
  const leftover = error instanceof ApiError ? showFieldErrors(form, error) : [UNEXPECTED_ERROR];
  if (leftover.length) toast(leftover.join(' '), { type: 'error' });
}

// ---------- History ----------

function selectTab(tab) {
  if (tab.dataset.direction === direction) return;
  for (const other of tabs) {
    const selected = other === tab;
    other.setAttribute('aria-selected', String(selected));
    other.tabIndex = selected ? 0 : -1;
  }
  panel.setAttribute('aria-labelledby', tab.id);
  direction = tab.dataset.direction;
  loadFirst();
}

/** Arrow keys move between the two tabs (WAI-ARIA tabs pattern, selection follows focus). */
function moveBetweenTabs(event) {
  const index = tabs.indexOf(event.currentTarget);
  const step = { ArrowRight: 1, ArrowLeft: -1, Home: -index, End: tabs.length - 1 - index }[event.key];
  if (step === undefined) return;
  event.preventDefault();
  const next = tabs[(index + step + tabs.length) % tabs.length];
  next.focus();
  selectTab(next);
}

async function loadFirst() {
  const asked = direction;
  version++;
  rows = new Map();
  list = el('ul', { class: 'gift-list', 'aria-labelledby': `tab-${asked}` });
  cursor = null;
  loadMore.hidden = true;
  region.setAttribute('aria-busy', 'true');
  region.replaceChildren(skeleton);
  try {
    const page = await api('GET', `${GIFTS}?direction=${asked}`);
    if (asked !== direction) return; // the other tab was chosen meanwhile
    page.items.forEach((gift) => place(gift));
    setCursor(page);
    loaded = true;
    showList();
  } catch (error) {
    if (asked !== direction) return;
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showListError(error);
  } finally {
    if (asked === direction) region.removeAttribute('aria-busy');
  }
}

async function showMore() {
  const asked = direction;
  try {
    const page = await withBusy(loadMoreButton, 'Đang tải', () =>
      api('GET', `${GIFTS}?direction=${asked}&cursor=${encodeURIComponent(cursor)}`),
    );
    if (asked !== direction) return;
    page.items.forEach((gift) => place(gift));
    setCursor(page);
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    toast(messageOf(error), { type: 'error' });
  }
}

function setCursor(page) {
  cursor = page.hasMore ? page.nextCursor : null;
  loadMore.hidden = !cursor;
}

/** Add a gift once: at the end (paging), or on top (just given, or new since the last reload). */
function place(gift, { top = false } = {}) {
  if (rows.has(gift.id)) return;
  const item = el('li', {}, giftRow(gift, { onOpen: openLetter }));
  rows.set(gift.id, item);
  if (top) list.prepend(item);
  else list.append(item);
  showList();
}

function openLetter(gift) {
  openGiftLetter(gift, names);
}

/** The list, or a short line when this tab has nothing yet. */
function showList() {
  if (rows.size > 0) {
    if (region.firstChild !== list) region.replaceChildren(list);
    return;
  }
  const text = direction === 'given' && !paused ? 'Tặng ngôi sao đầu tiên nhé.' : 'Chưa có ngôi sao nào.';
  region.replaceChildren(el('div', { class: 'empty' }, el('p', { class: 'empty__title', text })));
}

function showListError(error) {
  region.replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: loadFirst }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}

// ---------- Refresh ----------

/** Wallet, PAUSED, and gifts newer than the ones on screen (gifts never change or go away, BR-SG-4). */
async function refresh() {
  if (refreshing || !loaded || pending > 0) return;
  refreshing = true;
  const startedAt = version;
  const asked = direction;
  try {
    const [couple, nextWallet, page] = await Promise.all([
      getCurrentCouple(),
      api('GET', WALLET),
      api('GET', `${GIFTS}?direction=${asked}`),
    ]);
    if (!couple) return location.replace('/');
    if (version !== startedAt || pending > 0 || asked !== direction) return;
    paused = couple.status === 'PAUSED';
    secrets?.setPaused(paused);
    showWallet(nextWallet);
    [...page.items].reverse().forEach((gift) => place(gift, { top: true }));
    if (rows.size === page.items.length) setCursor(page);
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    refreshing = false;
  }
}

/** Run a change on the server (see `version`). */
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

// ---------- Helpers ----------

/** The couple ended while the page was open: the home page shows what to do next. */
function reloadIfUnpaired(error) {
  if (!(error instanceof ApiError) || error.code !== 'NOT_IN_COUPLE') return false;
  location.replace('/');
  return true;
}

function messageOf(error) {
  return error instanceof ApiError ? error.message : UNEXPECTED_ERROR;
}

function showLoadError(error) {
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
