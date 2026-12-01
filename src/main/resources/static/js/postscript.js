// Status as a hand-drawn thought cloud above each name in the couple seal (SPEC §5.4,
// DESIGN-SYSTEM §4): the words sit in the middle of the cloud. The ink (words and cloud) fades with
// the Status's age (server time), the partner's new words are written in stroke by stroke, saved
// words dry, deleted ones are struck through, expired ones evaporate and leave a pale empty cloud.
// Every motion answers an action or new data; the first render has none.
//
//   const line = mountPostscript(slot, { mine: true, status, now, onSave, onClear });
//   line.update(nextStatus, nextNow);   // after each refresh
//   line.lock(true);                    // couple PAUSED
//
// User text only enters the page through el() (text nodes). The only inline styles are this
// component's own variables (--postscript-age, --ink-duration) and the textarea height.

import { $, el, icon } from './dom.js';
import { attachCounter, clearFieldErrors, showFieldErrors } from './form.js';
import { formatWrittenAt } from './format.js';
import { toast } from './toast.js';

/** status.max-length on the server (BR-ST-1). Only drives the counter: the server decides. */
export const STATUS_MAX_LENGTH = 60;
/** The counter appears once at most this many characters are left. */
const COUNTER_FROM = 10;
/** Writing in takes longer for a longer line, within these bounds (ms). */
const WRITE_MIN = 500;
const WRITE_MAX = 1200;

let sequence = 0;

/**
 * @param {HTMLElement} root empty element that becomes the .postscript
 * @param {{
 *   mine?: boolean,                 // the caller's own line: can write, edit and delete
 *   name?: string,                  // partner's display name (accessible name, announcements)
 *   status?: {content: string, setAt: string, expiresAt: string} | null,
 *   now?: string,                   // server time from GET /api/statuses
 *   locked?: boolean,               // couple PAUSED: own line read-only
 *   onSave?: (content: string) => Promise<object>,  // resolves with the saved status
 *   onClear?: () => Promise<void>,
 *   onError?: (error: Error) => void,               // errors not tied to the field
 * }} options
 * @returns {{update(status, now): void, lock(locked: boolean): void,
 *   edit(text?: string, options?: {focus?: boolean}): void,
 *   showErrors(error, options?: {focus?: boolean}): void, isEditing(): boolean}}
 */
export function mountPostscript(root, options = {}) {
  const { mine = false, name = '', onSave, onClear, onError = showErrorToast } = options;
  const id = `postscript-${++sequence}`;
  let current = options.status ?? null;
  let serverNow = toDate(options.now);
  let locked = Boolean(options.locked);
  let editing = null; // { initial, form, input }
  let busy = false; // a save, a delete or a motion is running
  let pending = null; // the latest update() that arrived while busy or editing

  // The partner's changes are read out once, without moving focus.
  const live = mine ? null : el('span', { class: 'visually-hidden', 'aria-live': 'polite' });

  root.classList.add('postscript');
  root.classList.toggle('postscript--mine', mine);
  root.setAttribute('role', 'group');
  root.setAttribute('aria-label', mine ? 'Trạng thái của bạn' : `Trạng thái của ${name}`);
  render();

  return {
    update,
    lock(value) {
      // Re-rendering replaces the cloud button, so only do it when something changes (focus stays).
      if (locked === Boolean(value)) return;
      locked = Boolean(value);
      if (locked && editing) editing = null;
      if (!busy) renderKeepingFocus();
    },
    edit: startEditing,
    showErrors(error, { focus = true } = {}) {
      if (editing) showFieldErrors(editing.form, error, { focus });
    },
    isEditing: () => editing != null,
  };

  // ---------- Rendering ----------

  function render() {
    root.classList.toggle('postscript--editing', editing != null);
    root.classList.toggle('postscript--locked', mine && locked);
    root.classList.toggle('postscript--empty', !current && !editing);
    root.style.setProperty('--postscript-age', String(ageOf(current, serverNow)));
    root.replaceChildren(...(editing ? [editing.form] : view()).filter(Boolean));
    if (live) root.append(live);
  }

  /** The cloud with its words, plus the delete button in its corner when the words are your own. */
  function view() {
    const writable = mine && !locked;
    const parts = [cloudArt(), el('span', { class: 'postscript__body' }, ...words()), note()];
    if (!writable) {
      // The partner's written cloud takes focus so keyboard and touch users can reveal when it was
      // written; your own locked cloud takes it so focus has somewhere to stay when it locks.
      return [el('div', { class: 'postscript__cloud', tabindex: mine || current ? '0' : null }, ...parts)];
    }
    // Your own cloud is one big button: tap it to write or to change what it says.
    const cloud = el(
      'button',
      { class: 'postscript__cloud', type: 'button', 'aria-label': editLabel(), dataset: { role: 'edit' }, onClick: () => startEditing(current?.content ?? '') },
      ...parts,
    );
    const corner = current && el('span', { class: 'postscript__corner' }, iconButton('i-trash', 'Xóa trạng thái', clearLine, 'clear'));
    return [cloud, corner];
  }

  /** Your own written cloud read as one button: what it does, when it was written, the words. */
  function editLabel() {
    return current ? `Sửa trạng thái, ${formatWrittenAt(current.setAt, serverNow)}: ${current.content}` : null;
  }

  function words() {
    if (current) return [el('span', { class: 'postscript__text' }, el('span', { class: 'postscript__ink' }, current.content))];
    if (mine && !locked) return [el('span', { class: 'postscript__prompt' }, 'Viết trạng thái')];
    return [el('span', { class: 'visually-hidden' }, 'Chưa viết')];
  }

  /** The small line at the bottom of the cloud: when it was written, or that the couple is paused. */
  function note() {
    if (mine && locked) return el('span', { class: 'postscript__note locked-note' }, icon('i-lock', { size: 'sm' }), 'Đang tạm ngưng');
    if (current) return el('span', { class: 'postscript__note' }, el('span', { class: 'postscript__when' }, formatWrittenAt(current.setAt, serverNow)));
    return null;
  }

  function cloudArt() {
    return icon('thought-cloud', { className: 'postscript__art' });
  }

  // ---------- Writing your own line ----------

  function startEditing(text = '', { focus = true } = {}) {
    if (!mine || locked || busy) return;
    const input = el('textarea', {
      class: 'postscript__input',
      id: `${id}-input`,
      name: 'content',
      rows: '1',
      'data-max': String(STATUS_MAX_LENGTH),
      'data-counter-from': String(COUNTER_FROM),
      'aria-label': 'Trạng thái của bạn',
      enterkeyhint: 'done',
      autocomplete: 'off',
      spellcheck: 'false',
    });
    input.value = text;
    // The words are written in the middle of the cloud; error and counter just below them.
    const cloud = el(
      'div',
      { class: 'postscript__cloud', onClick: (event) => event.target === input || input.focus() },
      cloudArt(),
      el(
        'div',
        { class: 'postscript__body' },
        input,
        el(
          'div',
          { class: 'field__footer' },
          el('span', { class: 'field__error', id: `${id}-error` }),
          el('span', { class: 'counter', 'aria-live': 'polite' }),
        ),
      ),
    );
    const form = el(
      'form',
      { class: 'postscript__form field', novalidate: true },
      cloud,
      el(
        'span',
        { class: 'postscript__corner' },
        iconButton('i-check', 'Lưu trạng thái', null, 'save', 'submit'),
        iconButton('i-close', 'Hủy', () => stopEditing(true), 'cancel'),
      ),
    );
    editing = { initial: text, form, input };

    form.addEventListener('submit', (event) => {
      event.preventDefault();
      save();
    });
    input.addEventListener('input', () => {
      // One line of handwriting: a pasted line break becomes a space.
      if (/[\r\n]/.test(input.value)) input.value = input.value.replace(/[\r\n]+/g, ' ');
      fitHeight(input);
    });
    input.addEventListener('keydown', (event) => {
      if (event.isComposing) return; // an input method is still building the character
      if (event.key === 'Enter' && !event.shiftKey) {
        event.preventDefault();
        form.requestSubmit();
      } else if (event.key === 'Escape') {
        event.preventDefault();
        stopEditing(true);
      }
    });
    // Leaving the line closes it only when nothing was changed; typed text is never thrown away.
    form.addEventListener('focusout', (event) => {
      if (busy || root.contains(event.relatedTarget)) return;
      if (editing?.input.value === editing?.initial) stopEditing(false);
    });

    render();
    attachCounter(input);
    fitHeight(input);
    if (focus) {
      input.focus();
      input.setSelectionRange(input.value.length, input.value.length);
    }
    play('postscript--opening', 'cloud-puff', 400);
  }

  function stopEditing(restoreFocus) {
    editing = null;
    root.classList.remove('postscript--opening');
    render();
    if (restoreFocus) focusMain();
    applyPending();
  }

  async function save() {
    if (busy || !editing) return;
    const { form, input } = editing;
    const button = $('[data-role="save"]', form);
    busy = true;
    input.readOnly = true;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    clearFieldErrors(form);
    try {
      const saved = await onSave(input.value);
      editing = null;
      current = saved;
      serverNow = toDate(saved.setAt);
      render();
      focusMain();
      await play('postscript--drying', 'ink-dry', 1200);
    } catch (error) {
      if (editing && error?.fields) {
        showFieldErrors(form, error).forEach((message) => onError(new Error(message)));
      } else {
        onError(error);
      }
    } finally {
      busy = false;
      if (editing?.form === form) {
        input.readOnly = false;
        button.disabled = false;
        button.removeAttribute('aria-busy');
      } else if (root.contains(form)) {
        // lock() closed the line while the save was running (couple paused): show the locked cloud.
        renderKeepingFocus();
      }
      applyPending();
    }
  }

  async function clearLine() {
    if (busy || !current) return;
    // Not disabling the buttons: a disabled button drops focus to the page. `busy` blocks repeats.
    busy = true;
    root.setAttribute('aria-busy', 'true');
    try {
      await onClear();
      await play('postscript--erasing', 'ink-erase', 900);
      current = null;
      render();
      focusMain();
    } catch (error) {
      render();
      onError(error);
    } finally {
      busy = false;
      root.removeAttribute('aria-busy');
      applyPending();
    }
  }

  // ---------- New data from the server ----------

  async function update(status, now) {
    if (busy || editing) {
      pending = { status, now };
      return;
    }
    const before = current;
    serverNow = toDate(now);
    current = status ?? null;
    // Still nothing written: leave the empty cloud (and the focus on it) as it is.
    if (!before && !current) return;
    if (before && current && before.content === current.content) return refreshInPlace();

    busy = true;
    try {
      if (before) await play(current ? 'postscript--fading' : 'postscript--evaporating', current ? 'ink-fade-out' : 'ink-evaporate', 900);
      render();
      if (current) {
        if (live) live.textContent = `Trạng thái của ${name}: ${current.content}`;
        const length = [...current.content].length;
        root.style.setProperty('--ink-duration', `${Math.min(WRITE_MAX, WRITE_MIN + length * 12)}ms`);
        await play('postscript--writing', 'ink-write', WRITE_MAX + 300);
      }
    } finally {
      busy = false;
      applyPending();
    }
  }

  /** Same words, maybe written again (new setAt): only the ink age and the time change. */
  function refreshInPlace() {
    root.style.setProperty('--postscript-age', String(ageOf(current, serverNow)));
    const when = $('.postscript__when', root);
    if (when) when.textContent = formatWrittenAt(current.setAt, serverNow);
    $('[data-role="edit"]', root)?.setAttribute('aria-label', editLabel());
  }

  function applyPending() {
    if (!pending || busy || editing) return;
    const { status, now } = pending;
    pending = null;
    update(status, now);
  }

  // ---------- Helpers ----------

  function iconButton(iconName, label, onClick, role, type = 'button') {
    return el(
      'button',
      { class: 'btn btn--icon', type, 'aria-label': label, dataset: { role }, onClick: onClick ?? null },
      icon(iconName),
    );
  }

  /** Back to the line's main control after editing, saving or deleting (the cloud when locked). */
  function focusMain() {
    ($('[data-role="edit"]', root) ?? $('.postscript__cloud[tabindex]', root))?.focus();
  }

  /** Re-render; if focus was inside the line, it stays on the line instead of dropping to the page. */
  function renderKeepingFocus() {
    const hadFocus = root.contains(document.activeElement);
    render();
    if (hadFocus) focusMain();
  }

  /**
   * Add a motion class, wait for its animation to end (or a fallback timeout, e.g. in a hidden
   * tab where animations do not run), then remove it.
   */
  function play(className, animationName, fallbackMs) {
    root.classList.add(className);
    return new Promise((resolve) => {
      const done = () => {
        root.removeEventListener('animationend', onEnd);
        clearTimeout(timer);
        root.classList.remove(className);
        resolve();
      };
      const onEnd = (event) => {
        if (event.animationName === animationName) done();
      };
      const timer = setTimeout(done, fallbackMs);
      root.addEventListener('animationend', onEnd);
    });
  }
}

/** 0 just written … 1 about to expire, from the server's clock (never the device's). */
function ageOf(status, now) {
  if (!status) return 0;
  const setAt = Date.parse(status.setAt);
  const expiresAt = Date.parse(status.expiresAt);
  const age = 1 - (expiresAt - now.getTime()) / (expiresAt - setAt);
  return Number.isFinite(age) ? Math.min(1, Math.max(0, Math.round(age * 1000) / 1000)) : 0;
}

function toDate(value) {
  return value ? new Date(value) : new Date();
}

/** Grow the textarea with its text (fallback where CSS field-sizing is not supported). */
function fitHeight(input) {
  if (CSS.supports('field-sizing', 'content')) return;
  input.style.height = 'auto';
  input.style.height = `${input.scrollHeight}px`;
}

/** Default for errors not tied to the field: the server's message (api.js always sets one). */
function showErrorToast(error) {
  toast(error.message, { type: 'error' });
}
