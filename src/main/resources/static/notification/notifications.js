// Notifications page (notification/notifications.html), SPEC §5.8, BR-NT-5.
// - Newest first, in two groups: "Hôm nay" and "Trước đó" (by the day in Asia/Ho_Chi_Minh), with
//   "Xem thêm" for older ones (cursor paging).
// - Clicking a notification marks it read, then goes to the page of its feature (js/notice.js).
//   Ctrl/⌘/Shift click opens that page in a new tab or window and marks the row read here.
// - "Đã đọc hết" sends upToId = the largest id loaded, so a notification that arrives meanwhile
//   stays unread (the user has not seen it).
// - The bell asks for the unread count every poll interval; when it grows, the newer notifications
//   are added on top. The relative times ("5 phút trước") are refreshed at the same moment.
// - No couple needed: an unpaired user gets pair request notifications too. Nothing locks on PAUSED.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, $$, el, icon } from '/js/dom.js';
import { formatRelative, isSameDay } from '/js/format.js';
import { withBusy } from '/js/form.js';
import { markRowRead, noticeRow } from '/js/notice.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';
import { toast } from '/js/toast.js';

// Shown when this page itself fails (not the server): same wording as api.js without a server message.
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const NOTIFICATIONS = '/api/notifications';

const shell = mountShell({ variant: 'app', active: 'notifications', nav: false, onUnread });
const main = $('#main');
const region = $('#notices-region');
const skeleton = region.firstElementChild;
const readAllButton = $('#read-all');
const loadMore = $('#load-more');
const loadMoreButton = $('#load-more-button');
const groups = el('div', { class: 'stack stack--xl' });
const today = group('Hôm nay', 'notices-today');
const earlier = group('Trước đó', 'notices-earlier');
const shown = new Set();
let maxId = 0;
let cursor = null;
let loaded = false;
let serverUnread = null;

readAllButton.addEventListener('click', readAll);
loadMoreButton.addEventListener('click', showOlder);
start();

async function start() {
  try {
    shell.setUser(await requireUser());
    main.removeAttribute('aria-busy');
    // The feature navigation only for a paired user (pages behind it need a couple).
    getCurrentCouple()
      .then((couple) => couple && shell.showNav())
      .catch(() => {});
    await loadFirst();
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

/** First page; on failure an error with "Thử lại" in the list's place. */
async function loadFirst() {
  region.setAttribute('aria-busy', 'true');
  region.replaceChildren(skeleton);
  loadMore.hidden = true;
  try {
    const page = await api('GET', NOTIFICATIONS);
    page.items.forEach((notice) => add(notice));
    setCursor(page);
    loaded = true;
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
    const page = await withBusy(loadMoreButton, 'Đang tải', () =>
      api('GET', `${NOTIFICATIONS}?cursor=${encodeURIComponent(cursor)}`),
    );
    page.items.forEach((notice) => add(notice));
    setCursor(page);
    showList();
  } catch (error) {
    showActionError(error);
  }
}

function setCursor(page) {
  cursor = page.hasMore ? page.nextCursor : null;
  loadMore.hidden = !cursor;
}

/** One notification into its group: at the end (paging) or at the top (newly arrived). */
function add(notice, { onTop = false } = {}) {
  if (shown.has(notice.id)) return;
  shown.add(notice.id);
  maxId = Math.max(maxId, notice.id);
  const list = (isSameDay(notice.createdAt) ? today : earlier).list;
  const item = el('li', {}, noticeRow(notice, { onOpen: open }));
  if (onTop) list.prepend(item);
  else list.append(item);
}

/** Mark read (if unread), then follow the link; a new-tab click only marks the row here. */
async function open(notice, event) {
  const link = event.currentTarget;
  const newTab = event.ctrlKey || event.metaKey || event.shiftKey;
  const unread = link.classList.contains('notice--unread');
  if (newTab) {
    if (unread) markRead(notice, link).catch(showActionError);
    return;
  }
  event.preventDefault();
  if (unread) {
    try {
      await markRead(notice, link);
    } catch (error) {
      if (redirectIfSignedOut(error)) return;
      // Not marked: it stays unread for next time. The page it leads to still opens.
    }
  }
  location.assign(link.href);
}

async function markRead(notice, link) {
  await api('POST', `${NOTIFICATIONS}/${notice.id}/read`);
  markRowRead(link);
  updateReadAll();
  shell.refreshUnread();
}

/** "Đã đọc hết": everything up to the newest notification on this page. */
async function readAll() {
  try {
    await withBusy(readAllButton, 'Đang đánh dấu', () => api('POST', `${NOTIFICATIONS}/read-all`, { upToId: maxId }));
    $$('.notice--unread', groups).forEach(markRowRead);
    serverUnread = null;
    readAllButton.hidden = true;
    $('.notice', groups)?.focus(); // the button is gone: keep focus on the list
    shell.refreshUnread();
  } catch (error) {
    showActionError(error);
  }
}

/** Every unread count the bell gets: refresh the times, fetch what is new, show or hide "Đã đọc hết". */
async function onUnread(count) {
  const grew = serverUnread != null && count > serverUnread;
  serverUnread = count;
  if (!loaded) return;
  refreshTimes();
  if (grew) await addNewer();
  updateReadAll();
}

/** Notifications newer than the newest one shown, on top of their group. */
async function addNewer() {
  try {
    const page = await api('GET', NOTIFICATIONS);
    page.items
      .filter((notice) => notice.id > maxId)
      .reverse()
      .forEach((notice) => add(notice, { onTop: true }));
    showList();
  } catch {
    // The bell keeps counting; the next round tries again.
  }
}

function refreshTimes() {
  const now = new Date();
  for (const time of $$('.notice__time', groups)) time.textContent = formatRelative(time.dateTime, now);
}

/**
 * Shown while something here is unread, or while older pages not loaded yet may still hold unread
 * ones (the server counts more than the rows shown).
 */
function updateReadAll() {
  const unreadShown = $$('.notice--unread', groups).length;
  const more = cursor != null && serverUnread != null && serverUnread > unreadShown;
  readAllButton.hidden = !loaded || shown.size === 0 || (unreadShown === 0 && !more);
}

/** The two groups (an empty one hidden), or the empty state. */
function showList() {
  today.section.hidden = today.list.childElementCount === 0;
  earlier.section.hidden = earlier.list.childElementCount === 0;
  if (shown.size > 0) {
    if (region.firstChild !== groups) region.replaceChildren(groups);
  } else {
    region.replaceChildren(
      el(
        'div',
        { class: 'empty' },
        el('img', { class: 'empty__art', src: '/img/empty-envelope.svg', alt: '' }),
        el('p', { class: 'empty__title', text: 'Chưa có thông báo nào' }),
      ),
    );
  }
  updateReadAll();
}

function group(title, id) {
  const list = el('ol', { class: 'notice-list', 'aria-labelledby': id });
  const section = el(
    'section',
    { class: 'notice-group', hidden: true },
    el('h3', { class: 'section-title section-title--sm', id }, title),
    list,
  );
  groups.append(section);
  return { section, list };
}

function showListError(error) {
  readAllButton.hidden = true;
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

/** Marking or loading more failed: say what the server said. */
function showActionError(error) {
  if (redirectIfSignedOut(error)) return;
  toast(messageOf(error), { type: 'error' });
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
