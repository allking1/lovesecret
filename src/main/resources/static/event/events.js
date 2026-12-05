// Events page (event/events.html), SPEC §5.5: the caller's own days to remember (only the owner sees
// them, BR-EV-1), nearest next milestone first (BR-EV-10), 20 per page with "Xem thêm".
// - "Thêm sự kiện" opens a form above the list: name, origin date as three boxes (js/date-input.js),
//   how to count (Ngày · Tháng · Năm · Sinh nhật). Sửa turns a card into the same form, filled in;
//   Xóa asks first, because the event and its reminders are gone for good.
// - Each card: postmark with the time already passed, name, origin date, the line about the next
//   milestone (js/event-card.js); on the milestone day that line is a gift badge.
// - PAUSED (BR-BR-2): banner, the add button is locked, no card can be changed; the list still shows.
// - The counts change at midnight (Asia/Ho_Chi_Minh), so the list reloads every minute while the tab
//   is visible and as soon as it comes back, unless a form is open or a change is on its way.

import { mountShell } from '/js/shell.js';
import { ApiError, api } from '/js/api.js';
import { $, el, icon } from '/js/dom.js';
import { createDateInput } from '/js/date-input.js';
import { COUNT_TYPES, eventMilestone } from '/js/event-card.js';
import { confirmDialog } from '/js/dialog.js';
import { attachCounters, clearFieldErrors, showFieldErrors, withBusy } from '/js/form.js';
import { everyWhileVisible } from '/js/refresh.js';
import { getCurrentCouple, redirectIfSignedOut, requireUser } from '/js/session.js';
import { toast } from '/js/toast.js';

const REFRESH_MS = 60_000;
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';
const EVENTS = '/api/events';
/** limits.event-name (BR-EV-2). */
const NAME_MAX_LENGTH = 100;

const shell = mountShell({ variant: 'app', active: 'events', bell: false });
const main = $('#main');
const region = $('#list-region');
const addSlot = $('#add-slot');
const addLock = $('#add-lock');
const addButton = $('#add-button');
const loadMore = $('#load-more');
const loadMoreButton = $('#load-more-button');
const skeleton = region.firstElementChild;
const list = el('ol', { class: 'event-list', 'aria-labelledby': 'list-title' });

/** id → {event, item: <li>, editing: form controller | null} */
const cards = new Map();
let cursor = null;
let paused = false;
let loaded = false;
let addForm = null;
let formCount = 0;

// A background reload must not overwrite what an add, edit or delete just changed (see diary.js).
let version = 0;
let pending = 0;
let refreshing = false;

addButton.addEventListener('click', openAddForm);
loadMoreButton.addEventListener('click', showMore);

start();

async function start() {
  try {
    const me = await requireUser();
    shell.setUser(me);
    const couple = await getCurrentCouple();
    if (!couple) return location.replace('/');
    setPaused(couple.status === 'PAUSED');
    addButton.disabled = false;
    main.removeAttribute('aria-busy');
    await loadFirst();
    if (location.hash === '#add' && !paused) openAddForm();
    everyWhileVisible(refresh, REFRESH_MS);
  } catch (error) {
    if (!redirectIfSignedOut(error)) showLoadError(error);
  }
}

// ---------- Loading ----------

async function loadFirst() {
  region.setAttribute('aria-busy', 'true');
  region.replaceChildren(skeleton);
  try {
    const page = await api('GET', EVENTS);
    page.items.forEach(place);
    setCursor(page);
    loaded = true;
    showList();
  } catch (error) {
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    showListError(error);
  } finally {
    region.removeAttribute('aria-busy');
  }
}

async function showMore() {
  try {
    const page = await withBusy(loadMoreButton, 'Đang tải', () =>
      api('GET', `${EVENTS}?cursor=${encodeURIComponent(cursor)}`),
    );
    // A card already shown is skipped: past midnight the order moves, so a page can repeat one.
    page.items.forEach(place);
    setCursor(page);
  } catch (error) {
    showActionError(error);
  }
}

function setCursor(page) {
  cursor = page.hasMore ? page.nextCursor : null;
  loadMore.hidden = !cursor;
}

// ---------- The list ----------

/** Nearest next milestone first, ties by id (BR-EV-10). */
function byNextMilestone(a, b) {
  return a.nextMilestone.date.localeCompare(b.nextMilestone.date) || a.id - b.id;
}

/** Show an event: update its card, or mount a new one where its next milestone puts it. */
function place(event) {
  const known = cards.get(event.id);
  if (known) {
    const moved = byNextMilestone(known.event, event) !== 0;
    known.event = event;
    if (!known.editing) renderCard(known);
    if (moved) position(known);
    return;
  }
  const card = { event, item: el('li'), editing: null };
  cards.set(event.id, card);
  renderCard(card);
  position(card);
}

/** Put the card's <li> where its order says, moving it only when it is not there already. */
function position(card) {
  const following = [...cards.values()]
    .filter((other) => other !== card && other.item.isConnected && byNextMilestone(card.event, other.event) < 0)
    .sort((a, b) => byNextMilestone(a.event, b.event))[0];
  const before = following ? following.item : null;
  if (card.item.parentNode === list && card.item.nextSibling === before) return;
  list.insertBefore(card.item, before);
}

function renderCard(card) {
  const { event } = card;
  const nameId = `event-${event.id}-name`;
  card.item.replaceChildren(
    el(
      'article',
      { class: 'card event-card', 'aria-labelledby': nameId },
      eventMilestone(event, { id: nameId }),
      paused
        ? null
        : el(
            'div',
            { class: 'event-card__actions' },
            el(
              'button',
              { type: 'button', class: 'btn btn--quiet', dataset: { role: 'edit' }, onClick: () => openEditForm(card) },
              icon('i-pen'),
              'Sửa',
            ),
            el(
              'button',
              { type: 'button', class: 'btn btn--quiet', dataset: { role: 'delete' }, onClick: () => deleteEvent(card) },
              icon('i-trash'),
              'Xóa',
            ),
          ),
    ),
  );
}

function remove(id) {
  const card = cards.get(id);
  if (!card) return;
  card.item.remove();
  cards.delete(id);
  showList();
}

/** The list, or the empty envelope when there is no event yet. */
function showList() {
  if (cards.size > 0) {
    if (region.firstChild !== list) region.replaceChildren(list);
    return;
  }
  region.replaceChildren(
    el(
      'div',
      { class: 'empty' },
      el('img', { class: 'empty__art', src: '/img/empty-envelope.svg', width: '150', height: '120', alt: '' }),
      el('p', { class: 'empty__title', text: 'Chưa có ngày nào được đánh dấu' }),
      el('p', { class: 'empty__text', text: 'Ngày yêu nhau, ngày cưới, sinh nhật người ấy… thêm vào để không lỡ một mốc nào.' }),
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

// ---------- The form (add, and edit in place) ----------

/**
 * @param {{event?: object, submitLabel: string, submitIcon: string, primary: boolean,
 *   onSubmit: (body: object, form: HTMLFormElement, button: HTMLButtonElement) => Promise<void>,
 *   onCancel: () => void, title: string}} options
 */
function buildForm({ event, submitLabel, submitIcon, primary, onSubmit, onCancel, title }) {
  const id = `event-form-${++formCount}`;
  const name = el('input', {
    class: 'input',
    id: `${id}-name`,
    name: 'name',
    autocomplete: 'off',
    'data-max': String(NAME_MAX_LENGTH),
    'data-counter-from': '20',
    placeholder: 'Ngày yêu nhau, Sinh nhật em…',
  });
  const date = createDateInput({ id: `${id}-origin` });
  const choices = el(
    'div',
    { class: 'segmented' },
    COUNT_TYPES.map(({ value, label }) =>
      el(
        'label',
        { class: 'segmented__option' },
        el('input', { type: 'radio', name: 'countTypeChoice', value }),
        el('span', { text: label }),
      ),
    ),
  );
  const countType = el(
    'fieldset',
    { class: 'field', name: 'countType' },
    el('legend', { class: 'field__label', text: 'Cách đếm' }),
    choices,
    el('div', { class: 'field__footer' }, el('span', { class: 'field__error' })),
  );
  const submit = el(
    'button',
    { type: 'submit', class: primary ? 'btn btn--primary' : 'btn btn--secondary' },
    icon(submitIcon),
    submitLabel,
  );
  const cancel = el('button', { type: 'button', class: 'btn btn--quiet', onClick: onCancel }, 'Hủy');
  const form = el(
    'form',
    { class: 'card event-form stack', novalidate: true, 'aria-label': title },
    el(
      'div',
      { class: 'field' },
      el('label', { class: 'field__label', for: name.id, text: 'Tên sự kiện' }),
      name,
      el('div', { class: 'field__footer' }, el('span', { class: 'field__error' }), el('span', { class: 'counter' })),
    ),
    el('div', { class: 'cluster cluster--top', style: '--cluster-gap: var(--space-4) var(--space-7)' }, date.node, countType),
    el('div', { class: 'cluster cluster--end' }, cancel, submit),
  );

  if (event) {
    name.value = event.name;
    date.set(event.originDate);
    form.elements.namedItem('countTypeChoice').value = event.countType;
  }
  attachCounters(form);
  form.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      e.preventDefault();
      onCancel();
    }
  });
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clearFieldErrors(form);
    const origin = date.value();
    if (origin.error) {
      showFieldErrors(form, { fields: { originDate: origin.error } });
      return;
    }
    const checked = form.elements.namedItem('countTypeChoice').value;
    const body = { name: name.value, originDate: origin.iso, countType: checked || null };
    await onSubmit(body, form, submit);
  });
  return { form, focus: () => name.focus() };
}

function openAddForm() {
  if (addForm || paused) return addForm?.focus();
  addForm = buildForm({
    submitLabel: 'Thêm',
    submitIcon: 'i-plus',
    primary: true,
    title: 'Thêm sự kiện',
    onCancel: closeAddForm,
    onSubmit: async (body, form, button) => {
      try {
        const created = await act(() => withBusy(button, 'Đang thêm', () => api('POST', EVENTS, body)));
        closeAddForm({ focusButton: false });
        place(created);
        showList();
        toast(`Đã thêm “${created.name}”.`);
        focusCard(created.id);
      } catch (error) {
        showFormError(form, error);
      }
    },
  });
  addLock.hidden = true;
  addSlot.replaceChildren(addForm.form);
  addForm.focus();
}

function closeAddForm({ focusButton = true } = {}) {
  addSlot.replaceChildren();
  addForm = null;
  addLock.hidden = false;
  if (focusButton) addButton.focus();
}

function openEditForm(card) {
  if (card.editing) return card.editing.focus();
  card.editing = buildForm({
    event: card.event,
    submitLabel: 'Lưu',
    submitIcon: 'i-check',
    primary: false,
    title: `Sửa “${card.event.name}”`,
    onCancel: () => closeEditForm(card),
    onSubmit: async (body, form, button) => {
      try {
        const updated = await act(() =>
          withBusy(button, 'Đang lưu', () => api('PATCH', `${EVENTS}/${card.event.id}`, body)),
        );
        closeEditForm(card, { focus: false });
        place(updated);
        toast(`Đã lưu “${updated.name}”.`);
        focusCard(updated.id);
      } catch (error) {
        if (error instanceof ApiError && error.status === 404) {
          // Deleted in another tab meanwhile.
          toast(error.message, { type: 'error' });
          remove(card.event.id);
          return;
        }
        showFormError(form, error);
      }
    },
  });
  card.item.replaceChildren(card.editing.form);
  card.editing.focus();
}

function closeEditForm(card, { focus = true } = {}) {
  card.editing = null;
  renderCard(card);
  if (focus) $('[data-role="edit"]', card.item)?.focus();
}

function focusCard(id) {
  const card = cards.get(id);
  if (card) $('[data-role="edit"]', card.item)?.focus();
}

async function deleteEvent(card) {
  const { event } = card;
  const confirmed = await confirmDialog({
    title: `Xóa “${event.name}”?`,
    message: 'Ngày này và các lời nhắc của nó sẽ mất hẳn, không lấy lại được.',
    confirmLabel: 'Xóa',
    danger: true,
    confirmIcon: 'i-trash',
  });
  if (!confirmed) return;
  const button = $('[data-role="delete"]', card.item);
  try {
    await act(() => (button ? withBusy(button, 'Đang xóa', run) : run()));
    remove(event.id);
    toast(`Đã xóa “${event.name}”.`);
    addButton.focus();
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) remove(event.id); // already gone
    showActionError(error);
  }

  function run() {
    return api('DELETE', `${EVENTS}/${event.id}`);
  }
}

/** Validation errors under their fields; anything else (limit reached, paused…) as a toast. */
function showFormError(form, error) {
  if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
  if (error instanceof ApiError && error.code === 'COUPLE_PAUSED') {
    toast(error.message, { type: 'error' });
    setPaused(true);
    return;
  }
  const leftover = error instanceof ApiError ? showFieldErrors(form, error) : [UNEXPECTED_ERROR];
  if (leftover.length) toast(leftover.join(' '), { type: 'error' });
}

/** An action failed for a reason not tied to a field: say what the server said. */
function showActionError(error) {
  if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
  toast(error?.message || UNEXPECTED_ERROR, { type: 'error' });
  if (error instanceof ApiError && error.code === 'COUPLE_PAUSED') setPaused(true);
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

// ---------- PAUSED ----------

/** Read only (BR-BR-2): banner, the add button locked, open forms closed, no Sửa / Xóa. */
function setPaused(value) {
  if (paused === value && loaded) return;
  paused = value;
  $('#paused-banner').hidden = !paused;
  $('#locked-note').hidden = !paused;
  addLock.disabled = paused;
  if (paused && addForm) closeAddForm({ focusButton: false });
  for (const card of cards.values()) {
    if (paused) card.editing = null;
    if (!card.editing) renderCard(card);
  }
}

// ---------- Refresh ----------

/** Reload as many events as are on screen (the counts and the order change at midnight). */
async function refresh() {
  if (refreshing || !loaded) return;
  if (addForm || [...cards.values()].some((card) => card.editing)) return;
  refreshing = true;
  const startedAt = version;
  try {
    const shown = cards.size;
    const [couple, page] = await Promise.all([getCurrentCouple(), api('GET', EVENTS)]);
    if (!couple) return location.replace('/');
    const items = [...page.items];
    let last = page;
    while (last.hasMore && items.length < shown) {
      last = await api('GET', `${EVENTS}?cursor=${encodeURIComponent(last.nextCursor)}`);
      items.push(...last.items);
    }
    if (version !== startedAt || pending > 0 || addForm) return;
    setPaused(couple.status === 'PAUSED');
    const fresh = new Set(items.map((event) => event.id));
    if (!last.hasMore) {
      for (const id of [...cards.keys()]) if (!fresh.has(id)) remove(id); // deleted in another tab
    }
    items.forEach(place);
    setCursor(last);
    showList();
  } catch (error) {
    // A failed background refresh keeps what is on screen; the next one tries again.
    if (redirectIfSignedOut(error) || reloadIfUnpaired(error)) return;
    console.error(error);
  } finally {
    refreshing = false;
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
