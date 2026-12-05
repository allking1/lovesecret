// A diary page (SPEC §5.3) or a saved copy (§5.9) as an .entry card, shared by the diary page, the
// home summary and the saved page (DESIGN-SYSTEM §4).
//
//   const page = mountEntry(entry, { now, receivedAt, onEdit, onWithdraw, onToggleSave });
//   timeline.append(el('li', {}, page.node));
//   page.update(nextEntry, nextNow, receivedAt);   // after each refresh
//   page.lock(true);                               // couple PAUSED
//
// The caller's own EDITABLE page (the server sends editRemainingMs only for those) shows "Chỉ mình
// bạn thấy" and a countdown; one shared one-second clock drives every countdown on screen, from
// editRemainingMs (server time) and performance.now(), so the user's own clock never matters. When
// it reaches zero the dashed frame dries into an ordinary page. This is display only: the server
// decides whether an edit or withdrawal still counts (SPEC §7.3).
//
// The own EDITABLE page also has "Đăng ngay" (BR-DI-7: the frame dries at once) and "Viết lại"
// (BR-DI-8: the page slides out and the caller shows it again as a DRAFT, in "Đang viết"). A DRAFT
// page has no countdown; it has "Đăng" (a fresh 5 minutes: the page slides out and the caller puts
// it on the timeline), Sửa (its editor saves with "Lưu nháp" or posts with "Đăng") and Thu hồi.
//
// User text only enters the page through el() (text nodes).

import { $, el, icon } from './dom.js';
import { confirmDialog } from './dialog.js';
import { attachCounter, clearFieldErrors, showFieldErrors, withBusy } from './form.js';
import { formatLetterDay, formatRemaining, formatTime } from './format.js';
import { toast } from './toast.js';

/** limits.diary-content on the server (BR-DI-1). Only drives the counter: the server decides. */
export const DIARY_MAX_LENGTH = 5000;
/** Error code of a change the server refused because the page is PUBLISHED (or was just saved). */
const WINDOW_CLOSED = 'DIARY_EDIT_WINDOW_CLOSED';
/** The counter appears once at most this many characters are left (a permanent "0/5000" is noise). */
export const COUNTER_FROM = 500;

let sequence = 0;

/**
 * @param {object} data a DiaryEntryResponse {id, mine, authorName, content, writtenAt, state,
 *   editableUntil?, editRemainingMs?, savedItemId?} or a SavedItemResponse {id, sourceType,
 *   sourceId, authorName, title?, content, writtenAt, savedAt, sourceExists}
 * @param {{
 *   now?: string,                 // server time of the response (year shown when not this year)
 *   receivedAt?: number,          // performance.now() when the response arrived
 *   compact?: boolean,            // home summary: three lines, no buttons
 *   locked?: boolean,             // couple PAUSED: no change of the page (saving still works)
 *   arriving?: boolean,           // the partner's page just appeared: written in top to bottom
 *   fresh?: boolean,              // just written: the ink dries
 *   onEdit?: (entry, content: string) => Promise<object>,     // resolves with the updated entry
 *   onWithdraw?: (entry) => Promise<void>,
 *   onPublish?: (entry) => Promise<object>,  // "Đăng ngay", resolves with the PUBLISHED entry
 *   onRedraft?: (entry) => Promise<object>,  // "Viết lại", resolves with the DRAFT entry
 *   onSubmit?: (entry, content: string) => Promise<object>,   // "Đăng" a DRAFT, resolves EDITABLE
 *   onMoved?: (entry) => void,               // after Viết lại / Đăng slid the page out: the new entry
 *   onToggleSave?: (entry, save: boolean) => Promise<number|null>, // resolves with savedItemId
 *   onUnsave?: (item) => Promise<void>,                        // saved page
 *   onCopyToDraft?: (text: string) => void,  // "Chép vào trang mới" after the window closed
 *   onPublished?: (entry) => void,           // own page turned PUBLISHED on screen
 *   onRemoved?: (entry) => void,             // withdrawn or unsaved, after it slid out
 *   onError?: (error: Error) => void,        // errors not tied to the field
 * }} [options]
 * @returns {{node: HTMLElement, update(entry, now?, receivedAt?): void, lock(locked: boolean): void,
 *   edit(text?: string, options?: {focus?: boolean}): void, isEditing(): boolean}}
 */
export function mountEntry(data, options = {}) {
  const { compact = false, onError = showErrorToast } = options;
  const saved = 'savedAt' in data;
  const id = `entry-${++sequence}`;
  let entry = data;
  let now = options.now;
  let locked = Boolean(options.locked);
  let deadline = deadlineOf(entry, options.receivedAt);
  let editing = null; // { form, input }
  let busy = false;
  let pending = null; // latest update() that arrived while editing or busy
  let countdown = null; // the .countdown span of the current render

  // Named by its date and signature, so a list of pages reads "1 tháng 12, 21:19, Khoa". Focusable
  // by a click or a tap (not by Tab): on a touch screen, tapping the page shows the time, as hovering
  // does with a mouse (.entry__time).
  const node = el('article', { class: 'entry', id, tabindex: '-1', 'aria-labelledby': `${id}-date ${id}-by` });
  const clock = { tick };
  render();
  if (options.arriving) play('entry--arriving', 'ink-flow');
  else if (options.fresh) play('entry--fresh', 'ink-dry');

  return {
    node,
    update,
    lock(value) {
      if (locked === Boolean(value)) return;
      locked = Boolean(value);
      if (locked) editing = null;
      if (!busy) renderKeepingFocus();
    },
    edit: startEditing,
    isEditing: () => editing != null,
  };

  // ---------- State ----------

  function isEditable() {
    return deadline != null;
  }

  /** The own page after "Viết lại" (BR-DI-8): no countdown, only the author sees it. */
  function isDraft() {
    return !saved && entry.mine && entry.state === 'DRAFT';
  }

  function update(next, nextNow = now, receivedAt = performance.now()) {
    if (editing || busy) {
      pending = { next, nextNow, receivedAt };
      return;
    }
    const changed =
      next.content !== entry.content ||
      next.state !== entry.state ||
      next.savedItemId !== entry.savedItemId ||
      next.sourceExists !== entry.sourceExists ||
      (next.editRemainingMs != null) !== isEditable();
    entry = next;
    now = nextNow;
    if (next.editRemainingMs != null) deadline = deadlineOf(next, receivedAt);
    else if (isEditable()) return publish(); // the server says the page is PUBLISHED now
    if (changed) renderKeepingFocus();
  }

  function applyPending() {
    if (!pending) return;
    const { next, nextNow, receivedAt } = pending;
    pending = null;
    update(next, nextNow, receivedAt);
  }

  /** The page turned PUBLISHED (5 minutes over, or "Đăng ngay"): the frame dries into an ordinary page. */
  function publish() {
    deadline = null;
    unwatch(clock);
    if (editing) {
      // Keep the text (saving it shows the server's answer), but the page is no longer private.
      node.firstChild.replaceWith(header());
      return Promise.resolve();
    }
    return play('entry--drying', 'entry-dry').then(() => {
      renderKeepingFocus();
      options.onPublished?.(entry);
    });
  }

  function tick(t) {
    const left = deadline - t;
    if (left <= 0) {
      publish();
      return;
    }
    if (countdown) countdown.lastChild.textContent = `còn ${formatRemaining(left)} để sửa`;
  }

  // ---------- Rendering ----------

  function render() {
    node.className = 'entry';
    node.classList.toggle('entry--editable', isEditable());
    node.classList.toggle('entry--draft', isDraft());
    node.classList.toggle('entry--compact', compact);
    countdown = null;
    node.replaceChildren(header(), ...(editing ? [editing.form] : body()), footer());
    if (isEditable()) watch(clock);
    else unwatch(clock);
  }

  function renderKeepingFocus() {
    const role = node.contains(document.activeElement) ? document.activeElement.dataset.role : null;
    render();
    if (role) $(`[data-role="${role}"]`, node)?.focus();
  }

  /** Focus a button of this page, or the page itself when that button is gone (window closed). */
  function focusRole(role) {
    const target = $(`[data-role="${role}"]`, node);
    if (target) return target.focus();
    node.tabIndex = -1;
    node.focus();
  }

  function header() {
    // The day is always shown; the time only while the page is hovered or focused (CSS). It stays in
    // the text, so a screen reader reads both.
    const written = entry.writtenAt;
    const date = el(
      'time',
      { class: 'entry__date', id: `${id}-date`, datetime: written },
      formatLetterDay(written, toDate(now)),
      el('span', { class: 'entry__time', text: `, ${formatTime(written)}` }),
    );
    const parts = [date];
    if (isDraft()) {
      parts.push(privateBadge());
    } else if (isEditable()) {
      parts.push(privateBadge());
      // PAUSED: the page stays private until its 5 minutes end, but there is nothing left to edit.
      if (!locked) {
        countdown = el('span', { class: 'countdown push entry__private', role: 'timer' }, icon('i-clock', { size: 'sm' }), '');
        parts.push(countdown);
      }
    } else if (editing && entry.mine && !saved) {
      // The page turned PUBLISHED while editing: it is public now, the text stays in the box.
      parts.push(el('span', { class: 'countdown push' }, icon('i-clock', { size: 'sm' }), 'hết giờ sửa'));
    }
    if (saved && !entry.sourceExists) parts.push(el('span', { class: 'badge badge--muted' }, 'Bản gốc đã bị xóa'));
    return el('div', { class: 'entry__header' }, parts);
  }

  function privateBadge() {
    return el('span', { class: 'badge entry__private' }, icon('i-eye-off', { size: 'sm' }), 'Chỉ mình bạn thấy');
  }

  function body() {
    const text = el('p', { class: 'entry__body', text: entry.content });
    return saved && entry.title ? [el('h3', { class: 'entry__title', text: entry.title }), text] : [text];
  }

  function footer() {
    const actions = compact ? [] : buttons();
    return el(
      'div',
      { class: 'entry__footer' },
      actions.length ? el('div', { class: 'entry__actions' }, actions) : null,
      el('span', { class: 'entry__signature', id: `${id}-by`, text: entry.mine ? 'Bạn' : entry.authorName }),
    );
  }

  function buttons() {
    if (editing) return [];
    if (saved) {
      return [button('unsave', 'btn--quiet', 'i-bookmark-filled', 'Bỏ lưu', unsave)];
    }
    if (entry.mine) {
      if (locked) return [];
      if (isDraft()) {
        return [
          button('submit', 'btn--primary', 'i-send', 'Đăng', (event) => submit(event.currentTarget, entry.content)),
          button('edit', 'btn--secondary', 'i-pen', 'Sửa', () => startEditing()),
          button('withdraw', 'btn--quiet', 'i-undo', 'Thu hồi', withdraw),
        ];
      }
      if (!isEditable()) return [];
      return [
        button('publish', 'btn--primary entry__private', 'i-send', 'Đăng ngay', publishNow),
        button('edit', 'btn--secondary entry__private', 'i-pen', 'Sửa', () => startEditing()),
        button('redraft', 'btn--quiet entry__private', 'i-quill', 'Viết lại', redraft),
        button('withdraw', 'btn--quiet entry__private', 'i-undo', 'Thu hồi', withdraw),
      ];
    }
    return [saveButton()];
  }

  function button(role, variant, iconName, label, onClick) {
    return el('button', { type: 'button', class: `btn ${variant}`, dataset: { role }, onClick }, icon(iconName), label);
  }

  function saveButton() {
    const isSaved = entry.savedItemId != null;
    return el(
      'button',
      {
        type: 'button',
        class: 'btn btn--secondary entry__save',
        'aria-pressed': String(isSaved),
        dataset: { role: 'save' },
        onClick: toggleSave,
      },
      icon(isSaved ? 'i-bookmark-filled' : 'i-bookmark'),
      isSaved ? 'Đã lưu' : 'Lưu',
    );
  }

  // ---------- Editing (own EDITABLE or DRAFT page) ----------

  function startEditing(text = entry.content, { focus = true } = {}) {
    if (locked || busy || !entry.mine || saved) return;
    const draft = isDraft();
    const input = el('textarea', {
      class: 'textarea textarea--lined',
      id: `${id}-content`,
      name: 'content',
      rows: '4',
      'data-max': String(DIARY_MAX_LENGTH),
      'data-counter-from': String(COUNTER_FROM),
    });
    input.value = text;
    // A DRAFT posts with the form's submit (Ctrl+Enter, like the composer) and keeps the text with
    // "Lưu nháp"; an EDITABLE page only saves its change.
    const submitButton = draft
      ? el('button', { type: 'submit', class: 'btn btn--primary', dataset: { role: 'submit-edit' } }, icon('i-send'), 'Đăng')
      : el('button', { type: 'submit', class: 'btn btn--secondary', dataset: { role: 'save-edit' } }, icon('i-check'), 'Lưu thay đổi');
    const keepDraft = draft
      ? el(
          'button',
          { type: 'button', class: 'btn btn--secondary', dataset: { role: 'save-draft' }, onClick: (event) => saveEdit(input, event.currentTarget) },
          icon('i-check'),
          'Lưu nháp',
        )
      : null;
    const cancel = el('button', { type: 'button', class: 'btn btn--quiet', dataset: { role: 'cancel' }, onClick: stopEditing }, 'Hủy');
    const form = el(
      'form',
      {
        class: 'entry__edit',
        novalidate: true,
        onSubmit: (event) => {
          event.preventDefault();
          if (draft) submit(submitButton, input.value);
          else saveEdit(input, submitButton);
        },
      },
      el(
        'div',
        { class: 'field' },
        el('label', { class: 'visually-hidden', for: input.id, text: draft ? 'Viết lại trang nhật ký' : 'Sửa trang nhật ký' }),
        input,
        el('div', { class: 'field__footer' }, el('span', { class: 'field__error' }), el('span', { class: 'counter' })),
      ),
      el('div', { class: 'entry__actions' }, [submitButton, keepDraft, cancel].filter(Boolean)),
    );
    form.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
        event.preventDefault();
        form.requestSubmit();
      } else if (event.key === 'Escape') {
        event.preventDefault();
        stopEditing();
      }
    });
    editing = { form, input };
    render();
    attachCounter(input);
    if (focus) {
      input.focus();
      input.setSelectionRange(input.value.length, input.value.length);
    }
  }

  function stopEditing() {
    editing = null;
    render();
    focusRole('edit');
    applyPending();
  }

  /** "Lưu thay đổi" (EDITABLE, same deadline) or "Lưu nháp" (DRAFT): PATCH the text. */
  async function saveEdit(input, submitButton) {
    if (busy || !editing) return;
    clearFieldErrors(editing.form);
    busy = true;
    const draft = isDraft();
    try {
      const next = await withBusy(submitButton, 'Đang lưu', () => options.onEdit(entry, input.value));
      entry = next;
      deadline = deadlineOf(next, performance.now());
      editing = null;
      busy = false;
      render();
      focusRole('edit');
      play('entry--fresh', 'ink-dry');
      toast(draft ? 'Đã lưu nháp.' : 'Đã lưu thay đổi.');
      applyPending();
    } catch (error) {
      busy = false;
      showChangeError(error, input);
    }
  }

  /** A refusal while the editor is open: under the field when it concerns the text. */
  function showChangeError(error, input) {
    if (!editing) return onError(error);
    if (error.fields) showFieldErrors(editing.form, error);
    else if (error.code === WINDOW_CLOSED) showWindowClosed(error, input);
    else onError(error);
  }

  /** The server refused the change: keep the text and offer to carry it into a new page. */
  function showWindowClosed(error, input) {
    deadline = null;
    unwatch(clock);
    entry = { ...entry, state: 'PUBLISHED' }; // public now: no "Chỉ mình bạn thấy"
    node.classList.remove('entry--editable', 'entry--draft');
    node.firstChild.replaceWith(header());
    showFieldErrors(editing.form, { fields: { content: error.message } });
    const actions = $('.entry__actions', editing.form);
    const copy = options.onCopyToDraft
      ? el(
          'button',
          {
            type: 'button',
            class: 'btn btn--secondary',
            dataset: { role: 'copy' },
            onClick: () => {
              const text = input.value;
              stopEditing(); // first: it focuses this page, the composer must win
              options.onCopyToDraft(text);
            },
          },
          icon('i-copy'),
          'Chép vào trang mới',
        )
      : null;
    actions.replaceChildren(...[copy, el('button', { type: 'button', class: 'btn btn--quiet', dataset: { role: 'cancel' }, onClick: stopEditing }, 'Đóng')].filter(Boolean));
  }

  // ---------- Publish now, rewrite, post again (BR-DI-7, BR-DI-8) ----------

  /** "Đăng ngay": the frame dries at once, the page is the partner's to read. */
  async function publishNow(event) {
    if (busy) return;
    const target = event.currentTarget;
    busy = true;
    try {
      const next = await withBusy(target, 'Đang đăng', () => options.onPublish(entry));
      entry = next;
      toast('Đã đăng trang nhật ký.');
      await publish();
      focusRole('publish'); // the button is gone: the page keeps the focus
    } catch (error) {
      if (error.code === WINDOW_CLOSED) {
        deadline = null;
        renderKeepingFocus();
      }
      onError(error);
    } finally {
      busy = false;
      applyPending();
    }
  }

  /** "Viết lại": the countdown stops and the page moves to "Đang viết" (the caller shows it there). */
  async function redraft(event) {
    if (busy) return;
    const target = event.currentTarget;
    busy = true;
    try {
      const next = await withBusy(target, 'Đang chuyển', () => options.onRedraft(entry));
      await moveOut(next);
      toast('Đã chuyển trang về Đang viết, không còn tính giờ.');
    } catch (error) {
      busy = false;
      if (error.code === WINDOW_CLOSED) {
        deadline = null;
        renderKeepingFocus();
      }
      onError(error);
      applyPending();
    }
  }

  /** "Đăng" a DRAFT with {@code text}: a fresh 5 minutes, the page moves to the top of the timeline. */
  async function submit(target, text) {
    if (busy) return;
    if (editing) clearFieldErrors(editing.form);
    busy = true;
    try {
      const next = await withBusy(target, 'Đang đăng', () => options.onSubmit(entry, text));
      editing = null;
      await moveOut(next);
      toast('Đã đăng trang nhật ký, còn 5 phút để sửa.');
    } catch (error) {
      busy = false;
      showChangeError(error, editing?.input);
      applyPending();
    }
  }

  /** Slide out, then hand the changed entry to the caller, who shows it in its new place. */
  async function moveOut(next) {
    unwatch(clock);
    await play('entry--leaving', 'letter-leave');
    node.remove();
    options.onMoved?.(next);
  }

  // ---------- Withdraw, save, unsave ----------

  async function withdraw(event) {
    if (busy) return;
    const target = event.currentTarget; // gone once the dialog has been awaited
    const ok = await confirmDialog({
      title: 'Thu hồi trang này?',
      message: 'Trang sẽ bị xóa hẳn, không lấy lại được.',
      confirmLabel: 'Thu hồi',
      danger: true,
      confirmIcon: 'i-undo',
    });
    if (!ok) return;
    busy = true;
    try {
      await withBusy(target, 'Đang thu hồi', () => options.onWithdraw(entry));
      await leave();
      toast('Đã thu hồi trang nhật ký.');
    } catch (error) {
      busy = false;
      if (error.code === WINDOW_CLOSED) {
        deadline = null;
        renderKeepingFocus();
      }
      onError(error);
      applyPending();
    }
  }

  async function toggleSave(event) {
    if (busy) return;
    const target = event.currentTarget;
    const save = entry.savedItemId == null;
    busy = true;
    try {
      const savedItemId = await withBusy(target, save ? 'Đang lưu' : 'Đang bỏ lưu', () => options.onToggleSave(entry, save));
      entry = { ...entry, savedItemId: save ? savedItemId : null };
      const next = saveButton();
      target.replaceWith(next);
      next.focus();
      if (save) next.classList.add('entry__save--marking');
      toast(save ? `Đã lưu trang của ${entry.authorName}.` : 'Đã bỏ lưu.');
    } catch (error) {
      onError(error);
    } finally {
      busy = false;
      applyPending();
    }
  }

  async function unsave(event) {
    if (busy) return;
    const target = event.currentTarget;
    if (!entry.sourceExists) {
      const ok = await confirmDialog({
        title: 'Bỏ lưu trang này?',
        message: 'Bản gốc đã bị xóa. Bỏ lưu thì trang này mất hẳn, không lấy lại được.',
        confirmLabel: 'Bỏ lưu',
        cancelLabel: 'Giữ lại',
        danger: true,
        confirmIcon: 'i-trash',
      });
      if (!ok) return;
    }
    busy = true;
    try {
      await withBusy(target, 'Đang bỏ lưu', () => options.onUnsave(entry));
      await leave();
      toast('Đã bỏ lưu.');
    } catch (error) {
      busy = false;
      onError(error);
      applyPending();
    }
  }

  /** Slide out, then leave the page (the caller removes the list item in onRemoved). */
  async function leave() {
    unwatch(clock);
    await play('entry--leaving', 'letter-leave');
    node.remove();
    options.onRemoved?.(entry);
  }

  /**
   * Add a motion class, wait for its animation to end (or a fallback timeout, e.g. in a hidden tab
   * where animations do not run), then remove it.
   */
  function play(className, animationName, fallbackMs = 1500) {
    node.classList.add(className);
    return new Promise((resolve) => {
      const done = () => {
        node.removeEventListener('animationend', onEnd);
        clearTimeout(timer);
        node.classList.remove(className);
        resolve();
      };
      const onEnd = (event) => {
        if (event.animationName === animationName) done();
      };
      const timer = setTimeout(done, fallbackMs);
      node.addEventListener('animationend', onEnd);
    });
  }
}

// ---------- One clock for every countdown on screen ----------

const clocks = new Set();
let ticker = null;

/** Keep ticking a page's countdown. Ticks at once on every call: each render makes a new span. */
function watch(clock) {
  clocks.add(clock);
  clock.tick(performance.now());
  ticker ??= setInterval(tickAll, 1000);
}

function unwatch(clock) {
  clocks.delete(clock);
  if (!clocks.size && ticker) {
    clearInterval(ticker);
    ticker = null;
  }
}

function tickAll() {
  const t = performance.now();
  for (const clock of [...clocks]) clock.tick(t);
}

// Background tabs slow timers down; catch up as soon as the tab is visible again.
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible') tickAll();
});

// ---------- Helpers ----------

/** performance.now() at which the own EDITABLE page closes, or null. */
function deadlineOf(entry, receivedAt = performance.now()) {
  return entry.mine && entry.editRemainingMs > 0 ? receivedAt + entry.editRemainingMs : null;
}

function toDate(value) {
  return value ? new Date(value) : new Date();
}

/** Default for errors not tied to the field: the server's message (api.js always sets one). */
function showErrorToast(error) {
  toast(error.message, { type: 'error' });
}
