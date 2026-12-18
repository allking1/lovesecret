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
// it on the timeline), Sửa (the writer saves with "Lưu nháp" or posts with "Đăng") and Thu hồi.
// Sửa opens js/diary-writer.js (a letter in a modal, turning pages as the text grows); the
// countdown runs there too, and text left unsaved when it closes comes back the next time.
//
// Every page is a letter (.letter-paper) whose text is cut to 4 lines (3 when compact).
// A click anywhere on the page (not on a button, not while editing, not after selecting text) or
// Enter on the focused page opens it in full in js/diary-reader.js; a cut page also has "Đọc tiếp".
// The reader offers Lưu / Đã lưu (partner's page) or Bỏ lưu (saved copy) through the same code as
// the page's own button, so both always agree.
//
// User text only enters the page through el() (text nodes).

import { $, el, icon } from './dom.js';
import { confirmDialog } from './dialog.js';
import { openDiaryReader } from './diary-reader.js';
import { openDiaryWriter } from './diary-writer.js';
import { withBusy } from './form.js';
import { formatLetterDay, formatRemaining, formatTime } from './format.js';
import { toast } from './toast.js';

export { COUNTER_FROM, DIARY_MAX_LENGTH } from './diary-writer.js';

/** Error code of a change the server refused because the page is PUBLISHED (or was just saved). */
const WINDOW_CLOSED = 'DIARY_EDIT_WINDOW_CLOSED';

let sequence = 0;

/**
 * @param {object} data a DiaryEntryResponse {id, mine, authorName, content, writtenAt, state,
 *   editableUntil?, editRemainingMs?, savedItemId?} or a SavedItemResponse {id, sourceType,
 *   sourceId, authorName, title?, content, writtenAt, savedAt, sourceExists} or a diary page of an
 *   ArchiveItemResponse {id, origin, mine, authorName, title, content, state, writtenAt}: read only,
 *   "Chưa đăng" on a page never published, "Đã lưu" on the partner's page the owner had saved
 * @param {{
 *   now?: string,                 // server time of the response (year shown when not this year)
 *   receivedAt?: number,          // performance.now() when the response arrived
 *   compact?: boolean,            // home summary: three lines, no buttons
 *   reader?: boolean,             // a click opens the page in full (default true)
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
 *   edit(text?: string): void, isEditing(): boolean, open(): void}}
 */
export function mountEntry(data, options = {}) {
  const { compact = false, reader: readable = true, onError = showErrorToast } = options;
  const saved = 'savedAt' in data;
  const archived = 'origin' in data; // kept in a Kỷ niệm (BR-BR-9): nothing can change any more
  const id = `entry-${++sequence}`;
  let entry = data;
  let now = options.now;
  let locked = Boolean(options.locked);
  let deadline = deadlineOf(entry, options.receivedAt);
  let editing = null; // { writer, timer } while the writer is open
  let unsaved = null; // text the writer was closed with, not saved yet
  let busy = false;
  let pending = null; // latest update() that arrived while editing or busy
  let countdown = null; // the .countdown span of the current render
  let clamped = null; // the .entry__body watched for being cut
  let reader = null; // the open reader, if any

  // Named by its date and signature, so a list of pages reads "1 tháng 12, 21:19, Khoa". Focusable
  // by a click or a tap (not by Tab): on a touch screen, tapping the page shows the time, as hovering
  // does with a mouse (.entry__time).
  const node = el('article', { class: 'entry', id, tabindex: '-1', 'aria-labelledby': `${id}-date ${id}-by` });
  const clock = { tick };
  if (readable) {
    node.addEventListener('click', onPageClick);
    node.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && event.target === node) {
        event.preventDefault();
        open();
      }
    });
  }
  render();
  if (options.arriving) play('entry--arriving', 'ink-flow');
  else if (options.fresh) play('entry--fresh', 'ink-dry');

  return {
    node,
    update,
    lock(value) {
      if (locked === Boolean(value)) return;
      locked = Boolean(value);
      if (locked) editing?.writer.close(); // PAUSED: nothing can be changed (its onClose keeps the text)
      if (!busy) renderKeepingFocus();
    },
    edit: startEditing,
    isEditing: () => editing != null,
    open,
  };

  // ---------- Reading in full ----------

  /** A click on the page itself opens it; buttons, the editor and a text selection do not. */
  function onPageClick(event) {
    if (event.target.closest('button, a, input, textarea, select, label, form')) return;
    const selection = getSelection();
    if (selection && !selection.isCollapsed && node.contains(selection.anchorNode)) return;
    open();
  }

  function open() {
    if (!readable || editing || reader || !node.isConnected) return;
    // Closing the reader gives the focus back to what had it: make that this page (Safari does not
    // focus a clicked button, a script's click() focuses nothing).
    if (!node.contains(document.activeElement)) node.focus({ preventScroll: true });
    const handle = openDiaryReader(entry, {
      now,
      privateNote: isEditable() || isDraft(),
      secret: isSecret(),
      action: readerAction,
    });
    reader = handle;
    handle.dialog.addEventListener('close', () => {
      if (reader === handle) reader = null;
    });
  }

  /** The button under the reader's page: same action, same state as the page's own button. */
  function readerAction() {
    if (saved) return options.onUnsave ? readerUnsaveButton() : null;
    if (entry.mine || !options.onToggleSave) return null;
    return readerSaveButton();
  }

  function readerSaveButton() {
    const isSaved = entry.savedItemId != null;
    const target = el(
      'button',
      {
        type: 'button',
        class: 'btn btn--secondary entry__save',
        'aria-pressed': String(isSaved),
        onClick: () =>
          changeSaved(target, (save) => {
            const next = readerSaveButton();
            target.replaceWith(next);
            next.focus();
            if (save) next.classList.add('entry__save--marking');
            $('[data-role="save"]', node)?.replaceWith(saveButton());
          }),
      },
      icon(isSaved ? 'i-bookmark-filled' : 'i-bookmark'),
      isSaved ? 'Đã lưu' : 'Lưu',
    );
    return target;
  }

  function readerUnsaveButton() {
    const target = el(
      'button',
      { type: 'button', class: 'btn btn--quiet', onClick: () => removeCopy(target, () => reader?.close()) },
      icon('i-bookmark-filled'),
      'Bỏ lưu',
    );
    return target;
  }

  // ---------- State ----------

  function isSecret() {
    return saved && entry.sourceType === 'SECRET';
  }

  function isEditable() {
    return deadline != null;
  }

  /** The own page after "Viết lại" (BR-DI-8): no countdown, only the author sees it. */
  function isDraft() {
    return !saved && !archived && entry.mine && entry.state === 'DRAFT';
  }

  /** A page of a Kỷ niệm that was never published when the couple ended. */
  function isUnpublished() {
    return archived && entry.state === 'DRAFT';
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
      // Keep the text in the writer (saving it shows the server's answer); the page is public now.
      editing.timer = null;
      editing.writer.setNote(timeUp());
      render();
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
    const remaining = `còn ${formatRemaining(left)} để sửa`;
    if (countdown) countdown.lastChild.textContent = remaining;
    if (editing?.timer) editing.timer.lastChild.textContent = remaining;
  }

  // ---------- Rendering ----------

  function render() {
    node.className = 'entry letter-paper';
    node.classList.toggle('entry--editable', isEditable());
    node.classList.toggle('entry--draft', isDraft() || isUnpublished());
    node.classList.toggle('entry--compact', compact);
    node.classList.toggle('entry--readable', readable && !editing);
    node.classList.toggle('entry--secret', isSecret());
    countdown = null;
    unwatchClamp();
    // A saved Secret (BR-SC-15): the cracked wax seal on the letter's top edge.
    const seal = isSecret() ? el('img', { class: 'entry__seal', src: '/img/seal-broken.svg', width: '76', height: '70', alt: '' }) : null;
    node.replaceChildren(seal ?? '', header(), ...body(), footer());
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
    if (archived) {
      if (isUnpublished()) parts.push(el('span', { class: 'badge badge--muted' }, icon('i-pen', { size: 'sm' }), 'Chưa đăng'));
      else if (!entry.mine) parts.push(el('span', { class: 'badge badge--muted' }, icon('i-bookmark-filled', { size: 'sm' }), 'Đã lưu'));
    } else if (isDraft()) {
      parts.push(privateBadge());
    } else if (isEditable()) {
      parts.push(privateBadge());
      // PAUSED: the page stays private until its 5 minutes end, but there is nothing left to edit.
      if (!locked) {
        countdown = el('span', { class: 'countdown push entry__private', role: 'timer' }, icon('i-clock', { size: 'sm' }), '');
        parts.push(countdown);
      }
    }
    if (saved && !entry.sourceExists) parts.push(el('span', { class: 'badge badge--muted' }, 'Bản gốc đã bị xóa'));
    return el('div', { class: 'entry__header' }, parts);
  }

  function privateBadge() {
    return el('span', { class: 'badge entry__private' }, icon('i-eye-off', { size: 'sm' }), 'Chỉ mình bạn thấy');
  }

  /** Title (saved Secret), the text cut to a few lines, and "Đọc tiếp" while it is cut. */
  function body() {
    const text = el('p', { class: 'entry__body', text: entry.content });
    const parts = saved && entry.title ? [el('h3', { class: 'entry__title', text: entry.title }), text] : [text];
    if (!readable) return parts;
    const more = el(
      'button',
      { type: 'button', class: 'entry__more', hidden: true, dataset: { role: 'more' }, onClick: open },
      'Đọc tiếp',
      icon('i-chevron-right', { size: 'sm' }),
    );
    clamped = text;
    // A cut page drops its blank lines, so the few lines shown hold text (not a lone "…" on the
    // empty line between two paragraphs). The reader shows the paragraphs as written.
    watchClamp(text, () => {
      text.textContent = entry.content;
      if (isCut(text)) text.textContent = withoutBlankLines(entry.content);
      more.hidden = !isCut(text);
    });
    return [...parts, more];
  }

  function unwatchClamp() {
    if (clamped) unwatchClampOf(clamped);
    clamped = null;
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
    if (editing || archived) return [];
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

  // ---------- Editing (own EDITABLE or DRAFT page), in js/diary-writer.js ----------

  /**
   * "Sửa": the page opens in the writer, on the same letter as the reader. Text left there unsaved
   * (the writer closed without saving) comes back the next time.
   */
  function startEditing(text = unsaved ?? entry.content) {
    if (locked || busy || editing || !entry.mine || saved || archived) return;
    const draft = isDraft();
    const timer = isEditable() ? el('span', { class: 'countdown', role: 'timer' }, icon('i-clock', { size: 'sm' }), '') : null;
    const writer = openDiaryWriter({
      title: letterTitle(),
      label: draft ? 'Viết lại trang nhật ký' : 'Sửa trang nhật ký',
      text,
      note: el('div', { class: 'cluster' }, privateBadge(), timer),
      signature: 'Bạn',
      // A DRAFT posts with Đăng (Ctrl+Enter) and keeps the text with Lưu nháp; an EDITABLE page only
      // saves its change, within the same 5 minutes.
      actions: draft
        ? [
            { label: 'Lưu nháp', icon: 'i-check', variant: 'secondary', role: 'save-draft', run: saveEdit },
            { label: 'Đăng', icon: 'i-send', variant: 'primary', role: 'submit-edit', submit: true, run: (value, button) => submit(button, value) },
          ]
        : [{ label: 'Lưu thay đổi', icon: 'i-check', variant: 'primary', role: 'save-edit', submit: true, run: saveEdit }],
      onClose: (value) => {
        if (editing?.writer !== writer) return; // saved, posted or moved on: nothing left to keep
        editing = null;
        unsaved = value === entry.content ? null : value;
        render();
        focusRole('edit');
        applyPending();
      },
    });
    editing = { writer, timer };
    if (timer) tick(performance.now());
  }

  /** The writer's work is done: close it, show the page as it is now, focus Sửa once it is gone. */
  function finishEditing() {
    const { writer } = editing;
    editing = null;
    unsaved = null;
    writer.dialog.addEventListener('close', () => focusRole('edit'), { once: true });
    writer.close();
    render();
  }

  /** "Lưu thay đổi" (EDITABLE, same deadline) or "Lưu nháp" (DRAFT): PATCH the text. */
  async function saveEdit(value, button) {
    if (busy || !editing) return;
    busy = true;
    const draft = isDraft();
    try {
      const next = await withBusy(button, 'Đang lưu', () => options.onEdit(entry, value));
      entry = next;
      deadline = deadlineOf(next, performance.now());
      busy = false;
      finishEditing();
      play('entry--fresh', 'ink-dry');
      toast(draft ? 'Đã lưu nháp.' : 'Đã lưu thay đổi.');
      applyPending();
    } catch (error) {
      busy = false;
      showChangeError(error);
    }
  }

  /** A refusal while the writer is open: under the letter when it concerns the text. */
  function showChangeError(error) {
    if (!editing) return onError(error);
    if (error.fields) editing.writer.showErrors(error);
    else if (error.code === WINDOW_CLOSED) showWindowClosed(error);
    else onError(error);
  }

  /** The server refused the change: keep the text and offer to carry it into a new page. */
  function showWindowClosed(error) {
    deadline = null;
    unwatch(clock);
    entry = { ...entry, state: 'PUBLISHED' }; // public now: no "Chỉ mình bạn thấy"
    render();
    const { writer } = editing;
    editing.timer = null;
    writer.setNote(timeUp());
    writer.showErrors({ fields: { content: error.message } });
    writer.setActions(
      options.onCopyToDraft
        ? [
            {
              label: 'Chép vào trang mới',
              icon: 'i-copy',
              variant: 'secondary',
              role: 'copy',
              run: (value) => {
                editing = null;
                unsaved = null;
                // Once this writer is gone, the composer opens with the text: one modal at a time.
                writer.dialog.addEventListener('close', () => options.onCopyToDraft(value), { once: true });
                writer.close();
                render();
              },
            },
          ]
        : [],
    );
  }

  /** In the writer, instead of the countdown, once the page is public. */
  function timeUp() {
    return el('div', { class: 'cluster' }, el('span', { class: 'countdown' }, icon('i-clock', { size: 'sm' }), 'hết giờ sửa'));
  }

  function letterTitle() {
    return `${formatLetterDay(entry.writtenAt, toDate(now))}, ${formatTime(entry.writtenAt)}`;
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
    busy = true;
    try {
      const next = await withBusy(target, 'Đang đăng', () => options.onSubmit(entry, text));
      if (editing) {
        const { writer } = editing;
        editing = null;
        unsaved = null;
        writer.close();
      }
      await moveOut(next);
      toast('Đã đăng trang nhật ký, còn 5 phút để sửa.');
    } catch (error) {
      busy = false;
      showChangeError(error);
      applyPending();
    }
  }

  /** Slide out, then hand the changed entry to the caller, who shows it in its new place. */
  async function moveOut(next) {
    unwatch(clock);
    unwatchClamp();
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

  function toggleSave(event) {
    const target = event.currentTarget;
    return changeSaved(target, (save) => {
      const next = saveButton();
      target.replaceWith(next);
      next.focus();
      if (save) next.classList.add('entry__save--marking');
    });
  }

  /**
   * Lưu / bỏ lưu the partner's page from {@code target} (the page's button or the reader's), then
   * {@code shown(save)} puts the new button(s) on screen before any refresh is applied.
   */
  async function changeSaved(target, shown) {
    if (busy) return;
    const save = entry.savedItemId == null;
    busy = true;
    try {
      const savedItemId = await withBusy(target, save ? 'Đang lưu' : 'Đang bỏ lưu', () => options.onToggleSave(entry, save));
      entry = { ...entry, savedItemId: save ? savedItemId : null };
      shown(save);
      toast(save ? `Đã lưu trang của ${entry.authorName}.` : 'Đã bỏ lưu.');
    } catch (error) {
      onError(error);
    } finally {
      busy = false;
      applyPending();
    }
  }

  function unsave(event) {
    return removeCopy(event.currentTarget);
  }

  /** "Bỏ lưu" a saved copy from {@code target}; {@code beforeLeave} runs once the server agreed. */
  async function removeCopy(target, beforeLeave) {
    if (busy) return;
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
      beforeLeave?.();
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
    unwatchClamp();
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

// ---------- One observer for every cut page on screen ----------

// Whether a page's text is cut depends on its width, so it is checked whenever the text box changes
// size (a ResizeObserver also reports once as soon as the box is laid out).
const clampChecks = new WeakMap();
const clampObserver = new ResizeObserver((records) => {
  for (const { target } of records) clampChecks.get(target)?.();
});

function watchClamp(text, check) {
  clampChecks.set(text, check);
  clampObserver.observe(text);
}

function unwatchClampOf(text) {
  clampChecks.delete(text);
  clampObserver.unobserve(text);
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

/** The text box shows fewer lines than its text has (line-clamp). */
function isCut(text) {
  return text.scrollHeight > text.clientHeight + 1;
}

function withoutBlankLines(content) {
  return content.replace(/\n[^\S\n]*(?:\n[^\S\n]*)+/g, '\n');
}

function toDate(value) {
  return value ? new Date(value) : new Date();
}

/** Default for errors not tied to the field: the server's message (api.js always sets one). */
function showErrorToast(error) {
  toast(error.message, { type: 'error' });
}
