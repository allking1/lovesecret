// Diary page (diary/diary.html), SPEC §5.3 and saving (§5.9): the composer, then the shared timeline,
// newest first (BR-DI-6), with "Xem thêm" for older pages.
// - The composer is a letter; a click opens js/diary-writer.js (pages turn as the text grows) with
//   "Lưu nháp" and "Viết". Closing the writer keeps the text: the composer shows its first lines and
//   the writer opens with it again. "Viết trang đầu tiên" and /diary/diary.html#composer-content
//   (the home page's link) open it too.
// - The caller's own EDITABLE pages (only the caller sees them, BR-DI-2) show "Chỉ mình bạn thấy", a
//   countdown, Đăng ngay (BR-DI-7), Sửa, Viết lại (BR-DI-8) and Thu hồi; the partner's pages a Lưu /
//   Đã lưu button (BR-DI-4). Each page is a js/diary-entry.js card.
// - "Đang viết" (BR-DI-8), between the composer and the timeline, only when there are any: the
//   caller's DRAFT pages, newest first, with Đăng, Sửa (Lưu nháp / Đăng) and Thu hồi. Viết lại moves a
//   page there and opens its editor; "Lưu nháp" beside the composer's "Viết" puts the new text there
//   directly; Đăng moves a page to the top of the timeline.
// - PAUSED (BR-BR-2): banner, the composer is locked, every change button disappears; Lưu still works.
// - The page refreshes every 30 s while visible: it reloads the first timeline page and every draft
//   and merges them by id, so a partner's page that just turned PUBLISHED appears where its writtenAt
//   puts it, which can be below the caller's newer pages, and a page rewritten or posted in another
//   tab moves to its list.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { mountEntry } from '/js/diary-entry.js';
import { openDiaryWriter } from '/js/diary-writer.js';
import { withBusy } from '/js/form.js';
import { formatLetterDay } from '/js/format.js';
import { everyWhileVisible } from '/js/refresh.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';
import { toast } from '/js/toast.js';

const REFRESH_MS = 30_000;
// Shown when this page itself fails (not the server): same wording as api.js without a server message.
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const ENTRIES = '/api/diary-entries';
const DRAFTS = `${ENTRIES}/drafts`;

const shell = mountShell({ variant: 'app', active: 'diary', bell: false });
const main = $('#main');
const region = $('#timeline-region');
const composer = $('#composer');
const composerLock = $('#composer-lock');
const composerText = $('#composer-text');
const loadMore = $('#load-more');
const loadMoreButton = $('#load-more-button');
const draftsSection = $('#drafts-section');
const draftList = $('#drafts-list');
const timelineTitle = $('#timeline-title');

/** Pages on screen by id: {entry, page (mountEntry handle), li}. */
const pages = new Map();
/** DRAFT pages on screen ("Đang viết") by id, same records. */
const drafts = new Map();
/** The records of both lists by their <li>, to walk a list in screen order. */
const byItem = new WeakMap();
const skeleton = region.firstElementChild;
const timeline = el('ol', { class: 'timeline', 'aria-label': 'Dòng thời gian' });
/** Cursor of the next older page (from the first load and "Xem thêm", never from a refresh). */
let cursor = null;
let paused = false;
let partnerName = '';
let loaded = false;
/** Text of a new page not written yet (the writer was closed with it). */
let unsent = '';
/** The writer of a new page while it is open. */
let composing = null;

// A background refresh must not overwrite what writing, editing, withdrawing or saving just
// changed: it may have read the timeline before that action committed. `version` moves on at the
// start and end of every action; a refresh that saw it move, or ran while an action was pending,
// throws its result away.
let version = 0;
let pending = 0;
let refreshing = false;

composer.addEventListener('click', () => openComposer());
loadMoreButton.addEventListener('click', showOlder);
composer.disabled = false;

start();

async function start() {
  try {
    const me = await requireUser();
    shell.setUser(me);
    // Sequential: for a user who is not paired, the timeline call would only log a 403.
    const couple = await getCurrentCouple();
    if (!couple) return location.replace('/');
    partnerName = couple.partner.displayName;
    showComposer();
    setPaused(couple.status === 'PAUSED');
    main.removeAttribute('aria-busy');
    if (location.hash === '#composer-content' && !paused) openComposer();
    await loadFirst();
    everyWhileVisible(refresh, REFRESH_MS);
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

/** First page of the timeline; on failure an error with "Thử lại" in the timeline's place. */
async function loadFirst() {
  region.setAttribute('aria-busy', 'true');
  region.replaceChildren(skeleton);
  try {
    const [page, draftItems] = await Promise.all([api('GET', ENTRIES), fetchDrafts()]);
    const receivedAt = performance.now();
    page.items.forEach((entry) => place(entry, { receivedAt }));
    draftItems.forEach((entry) => place(entry, { receivedAt }));
    setCursor(page);
    loaded = true;
    showTimeline();
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showListError(error);
  } finally {
    region.removeAttribute('aria-busy');
  }
}

async function showOlder() {
  try {
    const page = await withBusy(loadMoreButton, 'Đang tải', () =>
      api('GET', `${ENTRIES}?cursor=${encodeURIComponent(cursor)}`),
    );
    const receivedAt = performance.now();
    page.items.forEach((entry) => place(entry, { receivedAt }));
    setCursor(page);
  } catch (error) {
    showActionError(error);
  }
}

/** Every DRAFT page of the caller: a person has only a few, so all pages of the list are read. */
async function fetchDrafts() {
  const items = [];
  let next = null;
  do {
    const page = await api('GET', next ? `${DRAFTS}?cursor=${encodeURIComponent(next)}` : DRAFTS);
    items.push(...page.items);
    next = page.hasMore ? page.nextCursor : null;
  } while (next);
  return items;
}

function setCursor(page) {
  cursor = page.hasMore ? page.nextCursor : null;
  loadMore.hidden = !cursor;
}

// ---------- The timeline ----------

/**
 * Show an entry in its list: "Đang viết" for a DRAFT, the timeline otherwise. Updates the card
 * already on screen, moves it when its state changed list (another tab), or mounts a new one where
 * (writtenAt, id) puts it. A card being edited stays where it is: the next save shows the truth.
 * @param {{receivedAt?: number, arriving?: boolean, fresh?: boolean, edit?: boolean}} options
 */
function place(entry, options = {}) {
  const isDraft = entry.state === 'DRAFT';
  const [list, other] = isDraft ? [drafts, pages] : [pages, drafts];
  const elsewhere = other.get(entry.id);
  if (elsewhere) {
    if (elsewhere.page.isEditing()) return;
    if (isDraft) remove(entry.id);
    else removeDraft(entry.id);
  }
  const { receivedAt = performance.now() } = options;
  const shown = list.get(entry.id);
  if (shown) {
    shown.entry = entry;
    shown.page.update(entry, undefined, receivedAt);
    return;
  }
  const known = isDraft ? mountDraft(entry, options) : mountPage(entry, options);
  list.set(entry.id, known);
  byItem.set(known.li, known);
  const ol = isDraft ? draftList : timeline;
  const next = [...ol.children].find((item) => newerFirst(entry, byItem.get(item).entry) < 0);
  ol.insertBefore(known.li, next ?? null);
  if (isDraft) {
    showDrafts();
    if (options.edit) known.page.edit();
  }
}

/** A timeline card. */
function mountPage(entry, { receivedAt = performance.now(), arriving = false, fresh = false }) {
  const li = el('li');
  const page = mountEntry(entry, {
    receivedAt,
    arriving,
    fresh,
    locked: paused,
    onEdit: editEntry,
    onWithdraw: withdrawEntry,
    onPublish: publishEntry,
    onRedraft: redraftEntry,
    onMoved: (next) => moved(entry.id, next),
    onToggleSave: toggleSave,
    onCopyToDraft: copyToDraft,
    onRemoved: () => remove(entry.id, { focusNeighbour: true }),
    onError: showActionError,
  });
  li.append(page.node);
  return { entry, page, li };
}

/** A card of "Đang viết". */
function mountDraft(entry, { receivedAt = performance.now(), fresh = false }) {
  const li = el('li');
  const page = mountEntry(entry, {
    receivedAt,
    fresh,
    locked: paused,
    onEdit: editEntry,
    onWithdraw: withdrawEntry,
    onSubmit: submitEntry,
    onMoved: (next) => moved(entry.id, next),
    onCopyToDraft: copyToDraft,
    onRemoved: () => removeDraft(entry.id, { focusNeighbour: true }),
    onError: showActionError,
  });
  li.append(page.node);
  return { entry, page, li };
}

/**
 * A card slid out after Viết lại (now a DRAFT: its editor opens in "Đang viết") or Đăng (now
 * EDITABLE: it lands at the top of the timeline and takes the focus).
 */
function moved(id, next) {
  if (next.state === 'DRAFT') {
    remove(id);
    place(next, { edit: true });
    return;
  }
  removeDraft(id);
  place(next, { fresh: true });
  showTimeline();
  const node = pages.get(next.id)?.page.node;
  if (node) {
    node.tabIndex = -1;
    node.focus();
  }
}

/** Take a page off the timeline (withdrawn here, or gone from the server's answer). */
function remove(id, { focusNeighbour = false } = {}) {
  const known = pages.get(id);
  if (!known) return;
  pages.delete(id);
  const neighbour = known.li.nextElementSibling ?? known.li.previousElementSibling;
  known.li.remove();
  if (pages.size === 0) showTimeline();
  if (!focusNeighbour) return;
  const target = neighbour?.querySelector('.entry') ?? (paused ? null : composer);
  if (target) {
    if (target !== composer) target.tabIndex = -1;
    target.focus();
  }
}

/** Take a page off "Đang viết" (withdrawn, posted, or gone from the server's answer). */
function removeDraft(id, { focusNeighbour = false } = {}) {
  const known = drafts.get(id);
  if (!known) return;
  drafts.delete(id);
  const neighbour = known.li.nextElementSibling ?? known.li.previousElementSibling;
  known.li.remove();
  showDrafts();
  if (!focusNeighbour) return;
  const target = neighbour?.querySelector('.entry') ?? (paused ? null : composer);
  if (target) {
    if (target !== composer) target.tabIndex = -1;
    target.focus();
  }
}

/**
 * "Đang viết" only exists while there is a page in it. Meanwhile the timeline shows its title too,
 * so its first page does not read as one more page being written.
 */
function showDrafts() {
  const none = drafts.size === 0;
  draftsSection.hidden = none;
  timelineTitle.className = none ? 'visually-hidden' : 'section-title section-title--sm';
}

/** Order of both lists: newest first, ties by id (BR-DI-6, BR-DI-8). */
function newerFirst(a, b) {
  return Date.parse(b.writtenAt) - Date.parse(a.writtenAt) || b.id - a.id;
}

/** The list, or the empty notebook when there is no page yet. */
function showTimeline() {
  if (pages.size > 0) {
    if (region.firstChild !== timeline) region.replaceChildren(timeline);
    return;
  }
  region.replaceChildren(
    el(
      'div',
      { class: 'empty' },
      el('img', { class: 'empty__art', src: '/img/empty-diary.svg', width: '210', height: '148', alt: '' }),
      el('p', { class: 'empty__title', text: 'Sổ còn trắng' }),
      paused
        ? null
        : el(
            'button',
            { type: 'button', class: 'btn btn--secondary', onClick: () => openComposer() },
            icon('i-quill'),
            'Viết trang đầu tiên',
          ),
    ),
  );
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

// ---------- Actions ----------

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

// ---------- The composer ----------

/** The composer letter: the first lines of the unsent text, or the prompt. */
function showComposer() {
  const text = unsent.trim();
  composer.classList.toggle('composer--draft', text !== '');
  composerText.textContent = text ? unsent : `Viết vài dòng cho ${partnerName} đọc…`;
}

/** Open the writer for a new page, with the unsent text (or {@code text}). */
function openComposer(text = unsent) {
  if (paused || composing) return;
  const writer = openDiaryWriter({
    title: formatLetterDay(new Date()),
    label: 'Viết trang mới',
    text,
    placeholder: `Viết vài dòng cho ${partnerName} đọc…`,
    signature: 'Bạn',
    actions: [
      { label: 'Lưu nháp', icon: 'i-check', variant: 'secondary', run: (value, button) => compose(button, 'Đang lưu', DRAFTS, value, saved) },
      { label: 'Viết', icon: 'i-quill', variant: 'primary', submit: true, run: (value, button) => compose(button, 'Đang ghi', ENTRIES, value, written) },
    ],
    onClose: (value) => {
      if (composing !== writer) return; // sent: compose() already emptied the draft
      composing = null;
      unsent = value;
      showComposer();
    },
  });
  composing = writer;
}

/** "Viết": a new EDITABLE page at the top of the timeline (BR-DI-1, BR-DI-2). */
function written(entry) {
  place(entry, { fresh: true });
  showTimeline();
  toast('Đã viết trang mới.');
}

/** "Lưu nháp": the text goes to "Đang viết" as a DRAFT, never counted down (BR-DI-8). */
function saved(entry) {
  place(entry, { fresh: true });
  toast('Đã lưu nháp vào Đang viết.');
}

/** Send the writer's text to {@code url}; on success close the writer, empty the draft, show the page. */
async function compose(button, busyLabel, url, text, show) {
  const writer = composing;
  try {
    const entry = await withBusy(button, busyLabel, () => act(() => api('POST', url, { content: text })));
    unsent = '';
    composing = null; // its onClose would keep the text
    writer.close();
    showComposer();
    show(entry);
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    const leftover = writer.showErrors(error);
    if (error instanceof ApiError && error.code === 'COUPLE_PAUSED') {
      setPaused(true);
      writer.close();
    }
    leftover.forEach((message) => toast(message, { type: 'error' }));
  }
}

function editEntry(entry, text) {
  return act(() => api('PATCH', `${ENTRIES}/${entry.id}`, { content: text }));
}

function withdrawEntry(entry) {
  return act(() => api('DELETE', `${ENTRIES}/${entry.id}`));
}

/** "Đăng ngay" (BR-DI-7). */
function publishEntry(entry) {
  return act(() => api('POST', `${ENTRIES}/${entry.id}/publish`));
}

/** "Viết lại" (BR-DI-8). */
function redraftEntry(entry) {
  return act(() => api('POST', `${ENTRIES}/${entry.id}/redraft`));
}

/** "Đăng" a DRAFT with its final text (BR-DI-8). */
function submitEntry(entry, text) {
  return act(() => api('POST', `${ENTRIES}/${entry.id}/submit`, { content: text }));
}

/** Save resolves with the new savedItemId, unsave with null (BR-DI-4, BR-SV-2). */
async function toggleSave(entry, save) {
  if (save) {
    const saved = await act(() => api('POST', '/api/saved-items', { sourceType: 'DIARY_ENTRY', sourceId: entry.id }));
    return saved.id;
  }
  await act(() => api('DELETE', `/api/saved-items/${entry.savedItemId}`));
  return null;
}

/** "Chép vào trang mới": the edit came too late, so the text moves into a new page's writer. */
function copyToDraft(text) {
  unsent = unsent.trim() ? `${unsent.trimEnd()}\n\n${text}` : text;
  showComposer();
  openComposer();
}

/** An action failed for a reason not tied to a field: say what the server said. */
function showActionError(error) {
  if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
  toast(error?.message || UNEXPECTED_ERROR, { type: 'error' });
  if (!(error instanceof ApiError)) return;
  if (error.code === 'COUPLE_PAUSED') setPaused(true);
  // The page changed meanwhile (withdrawn elsewhere, already saved in another tab): show what is true.
  else if (error.status === 404 || error.status === 409) refresh();
}

// ---------- PAUSED ----------

/** Read-only except saving (BR-BR-2): banner, locked composer, no button that changes a page. */
function setPaused(value) {
  if (paused === value && loaded) return;
  paused = value;
  $('#paused-banner').hidden = !paused;
  $('#composer-locked-note').hidden = !paused;
  $('#composer-hint').hidden = paused; // "5 phút để sửa" means nothing while nothing can be written
  composerLock.disabled = paused;
  if (paused) composing?.close(); // its onClose keeps the text for later
  for (const { page } of [...pages.values(), ...drafts.values()]) page.lock(paused);
  if (pages.size === 0 && loaded) showTimeline(); // the empty state's "Viết trang đầu tiên"
}

// ---------- Refresh ----------

/** Show what is true now: paused or not, the newest pages, own pages that turned PUBLISHED, drafts. */
async function refresh() {
  if (refreshing || !loaded) return;
  refreshing = true;
  const startedAt = version;
  try {
    const [couple, page, draftItems] = await Promise.all([getCurrentCouple(), api('GET', ENTRIES), fetchDrafts()]);
    if (!couple) return location.replace('/');
    if (version !== startedAt || pending > 0) return;
    const receivedAt = performance.now();
    setPaused(couple.status === 'PAUSED');
    merge(page, receivedAt);
    mergeDrafts(draftItems, receivedAt);
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    refreshing = false;
  }
}

/** Merge a fresh first page into the timeline by id. */
function merge(page, receivedAt) {
  const fresh = new Set(page.items.map((entry) => entry.id));
  const oldest = page.items.at(-1);
  // A page the first page should contain but does not was withdrawn (in another tab).
  for (const [id, known] of pages) {
    const covered = !page.hasMore || (oldest && newerFirst(known.entry, oldest) < 0);
    if (!fresh.has(id) && covered && !known.page.isEditing()) remove(id);
  }
  const arrived = page.items.filter((entry) => !entry.mine && !pages.has(entry.id)).length;
  for (const entry of page.items) place(entry, { receivedAt, arriving: !entry.mine && !pages.has(entry.id) });
  if (pages.size === 0 && !page.hasMore) loadMore.hidden = true;
  showTimeline();
  if (arrived > 0) $('#timeline-status').textContent = `${partnerName} vừa viết ${arrived} trang mới.`;
}

/** Replace "Đang viết" with the server's full list (withdrawn or posted elsewhere drops out). */
function mergeDrafts(items, receivedAt) {
  const fresh = new Set(items.map((entry) => entry.id));
  for (const [id, known] of drafts) {
    if (!fresh.has(id) && !known.page.isEditing()) removeDraft(id);
  }
  for (const entry of items) place(entry, { receivedAt });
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
