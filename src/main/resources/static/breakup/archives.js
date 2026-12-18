// Kỷ niệm page (breakup/archives.html), SPEC BR-BR-7 / BR-BR-9: every archive of the caller, the
// latest ended first, each a bundle of letters (js/keepsake.js) leading to its own page, with
// "Xem thêm" for older ones. Archives can be read whether or not the caller is paired now, so the
// feature navigation only shows once a couple is found (as on the Account page).
// Asking for the list also records an ENDED that is due (BR-BR-3), so a couple that just ended
// shows up here at once. Archives never change, so the page does not refresh itself.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { withBusy } from '/js/form.js';
import { keepsake } from '/js/keepsake.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';
import { toast } from '/js/toast.js';

// Shown when this page itself fails (not the server): same wording as api.js without a server message.
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const ARCHIVES = '/api/archives';

const shell = mountShell({ variant: 'app', nav: false });
const main = $('#main');
const region = $('#archives-region');
const skeleton = region.firstElementChild;
const loadMore = $('#load-more');
const loadMoreButton = $('#load-more-button');
const list = el('ul', { class: 'keepsake-grid', 'aria-label': 'Các kỷ niệm' });
const shown = new Set();
let cursor = null;

loadMoreButton.addEventListener('click', showOlder);
start();

async function start() {
  try {
    shell.setUser(await requireUser());
    main.removeAttribute('aria-busy');
    showNavIfPaired();
    await loadFirst();
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

/** The feature navigation only makes sense once paired (SPEC §8). */
async function showNavIfPaired() {
  try {
    if (await getCurrentCouple()) shell.showNav();
  } catch (error) {
    console.error(error);
  }
}

/** First page; on failure an error with "Thử lại" in the list's place. */
async function loadFirst() {
  region.setAttribute('aria-busy', 'true');
  region.replaceChildren(skeleton);
  try {
    const page = await api('GET', ARCHIVES);
    page.items.forEach(append);
    setCursor(page);
    showList();
  } catch (error) {
    if (redirectIfSignedOut(error)) return;
    showListError(error);
  } finally {
    region.removeAttribute('aria-busy');
  }
}

async function showOlder() {
  try {
    const page = await withBusy(loadMoreButton, 'Đang tải', () => api('GET', `${ARCHIVES}?cursor=${encodeURIComponent(cursor)}`));
    page.items.forEach(append);
    setCursor(page);
  } catch (error) {
    if (redirectIfSignedOut(error)) return;
    toast(messageOf(error), { type: 'error' });
  }
}

function setCursor(page) {
  cursor = page.hasMore ? page.nextCursor : null;
  loadMore.hidden = !cursor;
}

function append(archive) {
  if (shown.has(archive.id)) return;
  shown.add(archive.id);
  list.append(el('li', {}, keepsake(archive)));
}

/** The bundles, or a line saying there is none yet (only reached by typing the address). */
function showList() {
  if (shown.size > 0) {
    region.replaceChildren(list);
    return;
  }
  region.replaceChildren(el('div', { class: 'empty' }, el('p', { class: 'empty__title', text: 'Chưa có kỷ niệm nào' })));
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
