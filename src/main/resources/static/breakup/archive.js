// One Kỷ niệm (breakup/archive.html?id=N), SPEC BR-BR-4 / BR-BR-9: read only.
// - Head: back to the Kỷ niệm page, "Bạn và Lan" (the partner's current name), first and last day.
// - Two tabs, "Nhật ký" and "Bí mật", oldest first like turning the pages of a notebook (decision of
//   18/12/2026). A tab loads the first time it is opened; "Xem thêm" brings the next page.
// - Diary pages are js/diary-entry.js letters without buttons: "Chưa đăng" on a page never published,
//   "Đã lưu" on the partner's page the caller had saved. A click opens the page in full.
// - Secrets are envelopes as they were when the couple ended (js/secret-card.js), each with a line
//   under it; a click reads it in the diary reader.
// Someone else's archive answers 404 like one that does not exist (SPEC §7.1): the server's message
// shows with a link back. Archives never change, so the page does not refresh itself.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { mountEntry } from '/js/diary-entry.js';
import { openDiaryReader } from '/js/diary-reader.js';
import { withBusy } from '/js/form.js';
import { ARCHIVES_PAGE, archiveSpan } from '/js/keepsake.js';
import { archivedNote, archivedSecretCard } from '/js/secret-card.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';
import { toast } from '/js/toast.js';

// Shown when this page itself fails (not the server): same wording as api.js without a server message.
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';

const shell = mountShell({ variant: 'app', nav: false });
const main = $('#main');
const id = new URLSearchParams(location.search).get('id');
const base = `/api/archives/${encodeURIComponent(id ?? '')}`;
let partnerName = '';

/** Each tab: its button, panel, what is shown, and where the next page starts. */
const tabs = [
  { type: 'DIARY_ENTRY', tab: $('#tab-diary'), panel: $('#panel-diary'), empty: 'Không có trang nào' },
  { type: 'SECRET', tab: $('#tab-secret'), panel: $('#panel-secret'), empty: 'Không có Bí mật nào' },
].map((t) => ({
  ...t,
  region: $('[data-region]', t.panel),
  skeleton: $('[data-region]', t.panel).firstElementChild,
  more: $('[data-more]', t.panel),
  list:
    t.type === 'SECRET'
      ? el('ul', { class: 'secret-grid', 'aria-label': 'Bí mật' })
      : el('ol', { class: 'timeline', 'aria-label': 'Nhật ký' }),
  shown: new Set(),
  cursor: null,
  loaded: false,
}));

for (const t of tabs) {
  t.tab.addEventListener('click', () => select(t));
  $('button', t.more).addEventListener('click', (event) => showOlder(t, event.currentTarget));
}
$('[role="tablist"]').addEventListener('keydown', onTabKey);

if (id == null) location.replace(ARCHIVES_PAGE);
else start();

async function start() {
  try {
    shell.setUser(await requireUser());
    showNavIfPaired();
    showHead(await api('GET', base));
    main.removeAttribute('aria-busy');
    load(tabs[0]);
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

function showHead(archive) {
  partnerName = archive.partner.displayName;
  const title = `Bạn và ${partnerName}`;
  $('#archive-title').textContent = title;
  $('#archive-dates').textContent = archiveSpan(archive);
  document.title = `${title} – LoveSecret`;
}

// ---------- Tabs ----------

function select(chosen) {
  for (const t of tabs) {
    const selected = t === chosen;
    t.tab.setAttribute('aria-selected', String(selected));
    t.tab.tabIndex = selected ? 0 : -1;
    t.panel.hidden = !selected;
  }
  if (!chosen.loaded) load(chosen);
}

/** ← → move between the two tabs (same as the styleguide's tabs). */
function onTabKey(event) {
  if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
  const index = tabs.findIndex((t) => t.tab === document.activeElement);
  if (index < 0) return;
  event.preventDefault();
  const next = tabs[(index + 1) % tabs.length];
  next.tab.focus();
  select(next);
}

// ---------- Items ----------

async function load(t) {
  t.loaded = true;
  t.region.setAttribute('aria-busy', 'true');
  t.region.replaceChildren(t.skeleton);
  try {
    const page = await api('GET', `${base}/items?type=${t.type}`);
    page.items.forEach((item) => append(t, item));
    setCursor(t, page);
    t.region.replaceChildren(t.shown.size > 0 ? t.list : el('div', { class: 'empty' }, el('p', { class: 'empty__title', text: t.empty })));
  } catch (error) {
    if (redirectIfSignedOut(error)) return;
    t.loaded = false;
    showTabError(t, error);
  } finally {
    t.region.removeAttribute('aria-busy');
  }
}

async function showOlder(t, button) {
  try {
    const url = `${base}/items?type=${t.type}&cursor=${encodeURIComponent(t.cursor)}`;
    const page = await withBusy(button, 'Đang tải', () => api('GET', url));
    page.items.forEach((item) => append(t, item));
    setCursor(t, page);
  } catch (error) {
    if (redirectIfSignedOut(error)) return;
    toast(messageOf(error), { type: 'error' });
  }
}

function setCursor(t, page) {
  t.cursor = page.hasMore ? page.nextCursor : null;
  t.more.hidden = !t.cursor;
}

function append(t, item) {
  if (t.shown.has(item.id)) return;
  t.shown.add(item.id);
  const node =
    t.type === 'SECRET'
      ? archivedSecretCard(item, { partnerName, onRead: read })
      : mountEntry(item, {}).node;
  t.list.append(el('li', {}, node));
}

/** A Secret in full, in the diary reader: the wax seal, its title, the line from under the envelope. */
function read(item) {
  openDiaryReader(item, {
    secret: true,
    signature: item.mine ? 'Bạn' : item.authorName,
    note: archivedNote(item, partnerName)
      .filter((part) => typeof part === 'string')
      .join(''),
  });
}

// ---------- Errors ----------

function showTabError(t, error) {
  t.region.replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: () => load(t) }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}

function messageOf(error) {
  return error instanceof ApiError ? error.message : UNEXPECTED_ERROR;
}

/** The archive itself did not load: the server's message; "Thử lại" unless it does not exist. */
function showLoadError(error) {
  main.removeAttribute('aria-busy');
  const gone = error instanceof ApiError && error.status === 404;
  main.replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: messageOf(error) }),
      gone
        ? el('a', { class: 'btn btn--secondary', href: ARCHIVES_PAGE }, icon('i-chevron-left'), 'Kỷ niệm')
        : el('button', { type: 'button', class: 'btn btn--secondary', onClick: () => location.reload() }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}
