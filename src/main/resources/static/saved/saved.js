// Saved page (saved/saved.html), SPEC §5.9: the caller's copies of the partner's diary pages (and
// opened Secrets from slice 8), most recently saved first, with "Xem thêm" for older ones.
// - Each copy is a js/diary-entry.js card: written date, content, the author's current name, "Bỏ lưu".
// - Unsaving a copy whose original was deleted asks first: the copy is then gone for good (BR-SV-3).
// - Unsaving still works while the couple is PAUSED (BR-BR-2), so nothing here locks.
// Only the caller changes this list, so it does not refresh itself.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { mountEntry } from '/js/diary-entry.js';
import { withBusy } from '/js/form.js';
import { redirectIfSignedOut, requireUser } from '/js/session.js';
import { toast } from '/js/toast.js';

// Shown when this page itself fails (not the server): same wording as api.js without a server message.
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const ITEMS = '/api/saved-items';

const shell = mountShell({ variant: 'app', active: 'saved', bell: false });
const main = $('#main');
const region = $('#saved-region');
const skeleton = region.firstElementChild;
const loadMore = $('#load-more');
const loadMoreButton = $('#load-more-button');
const list = el('ol', { class: 'timeline', 'aria-label': 'Những trang đã lưu' });
const shown = new Set();
let cursor = null;

loadMoreButton.addEventListener('click', showOlder);
start();

async function start() {
  try {
    shell.setUser(await requireUser());
    main.removeAttribute('aria-busy');
    await loadFirst();
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

/** First page; on failure an error with "Thử lại" in the list's place. */
async function loadFirst() {
  region.setAttribute('aria-busy', 'true');
  region.replaceChildren(skeleton);
  try {
    const page = await api('GET', ITEMS);
    page.items.forEach(append);
    setCursor(page);
    showList();
  } catch (error) {
    if (redirectIfSignedOut(error) || goHomeIfUnpaired(error)) return;
    showListError(error);
  } finally {
    region.removeAttribute('aria-busy');
  }
}

async function showOlder() {
  try {
    const page = await withBusy(loadMoreButton, 'Đang tải', () => api('GET', `${ITEMS}?cursor=${encodeURIComponent(cursor)}`));
    page.items.forEach(append);
    setCursor(page);
  } catch (error) {
    showActionError(error);
  }
}

function setCursor(page) {
  cursor = page.hasMore ? page.nextCursor : null;
  loadMore.hidden = !cursor;
}

/** One copy at the end of the list (the server sends them in display order). */
function append(item) {
  if (shown.has(item.id)) return;
  shown.add(item.id);
  const li = el('li');
  const card = mountEntry(item, {
    onUnsave: () => api('DELETE', `${ITEMS}/${item.id}`),
    onRemoved: () => removed(item.id, li),
    onError: showActionError,
  });
  li.append(card.node);
  list.append(li);
}

/** After the card slid out: drop it, keep focus nearby, show the empty state when none is left. */
function removed(id, li) {
  shown.delete(id);
  const neighbour = li.nextElementSibling ?? li.previousElementSibling;
  li.remove();
  if (shown.size === 0) return cursor ? showOlder() : showList({ focus: true });
  const target = neighbour?.querySelector('.entry');
  if (target) {
    target.tabIndex = -1;
    target.focus();
  }
}

/** The list, or an invitation to the diary when nothing is saved. */
function showList({ focus = false } = {}) {
  if (shown.size > 0) {
    if (region.firstChild !== list) region.replaceChildren(list);
    return;
  }
  const link = el('a', { class: 'btn btn--secondary', href: '/diary/diary.html' }, icon('i-diary'), 'Mở nhật ký');
  region.replaceChildren(el('div', { class: 'empty' }, el('p', { class: 'empty__title', text: 'Chưa lưu trang nào' }), link));
  if (focus) link.focus();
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

/** Unsaving or loading more failed: say what the server said. */
function showActionError(error) {
  if (redirectIfSignedOut(error) || goHomeIfUnpaired(error)) return;
  toast(error?.message || UNEXPECTED_ERROR, { type: 'error' });
}

/** Saved items need a couple (403 NOT_IN_COUPLE): the home page shows how to pair. */
function goHomeIfUnpaired(error) {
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
