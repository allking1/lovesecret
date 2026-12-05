// Writing a diary page (SPEC §5.3) in a modal, on the same letter as js/diary-reader.js: the text
// fills pages of --diary-lines ruled lines and, as it grows past the last line, the letter turns to
// a new page by itself, so the writer always sees how far they have written ("Trang 2 / 3").
// Used for a new page (the composer of diary/diary.html) and for Sửa (an own EDITABLE or DRAFT page).
//
//   const writer = openDiaryWriter({
//     title: '5 tháng 12', label: 'Viết trang mới', text: '', placeholder: 'Viết vài dòng…',
//     actions: [{ label: 'Viết', icon: 'i-quill', variant: 'primary', submit: true, run: (text, button) => … }],
//     onClose: (text) => keepTheDraft(text),
//   });
//   writer.showErrors(apiError);   // under the letter, like showFieldErrors()
//   writer.close();
//
// How the pages work: the textarea grows with its text (never scrolls itself) inside a viewport
// exactly one page high; the viewport is scrolled by whole pages to the page that holds the caret,
// so every line of text stays on a ruled line of the letter. Moving the caret (typing, arrows, a
// click) shows its page; "Trang trước" / "Trang sau" only look, until the caret moves again.
//
// User text only enters through the textarea's value.

import { $, el, icon } from './dom.js';
import { attachCounter, clearFieldErrors, showFieldErrors } from './form.js';
import { openModal } from './modal.js';

/** limits.diary-content on the server (BR-DI-1). Only drives the counter: the server decides. */
export const DIARY_MAX_LENGTH = 5000;
/** The counter appears once at most this many characters are left (a permanent "0/5000" is noise). */
export const COUNTER_FROM = 500;

let sequence = 0;

/**
 * @param {{
 *   title: string,                 // modal title: the page's date, handwritten
 *   label: string,                 // accessible name of the text box
 *   text?: string,
 *   placeholder?: string,
 *   hint?: string,                 // one line under the letter (e.g. "Bạn có 5 phút để sửa sau khi ghi.")
 *   note?: Node,                   // above the letter (e.g. "Chỉ mình bạn thấy" and the countdown)
 *   signature?: string,
 *   actions: Array<{label: string, icon: string, variant: string, role?: string, submit?: boolean,
 *     run: (text: string, button: HTMLButtonElement) => Promise<unknown>}>,
 *   onClose?: (text: string) => void,   // the text as it was left (kept as a draft by the caller)
 * }} options
 */
export function openDiaryWriter({ title, label, text = '', placeholder, hint, note, signature, actions, onClose }) {
  const id = `writer-${++sequence}`;
  const input = el('textarea', {
    class: 'diary-writer__input',
    id: `${id}-content`,
    name: 'content',
    rows: '1',
    placeholder,
    'data-max': String(DIARY_MAX_LENGTH),
    'data-counter-from': String(COUNTER_FROM),
  });
  input.value = text;
  const mirror = el('div', { class: 'diary-writer__mirror' });
  const viewport = el(
    'div',
    { class: 'diary-writer__viewport' },
    input,
    el('div', { class: 'diary-writer__spacer', 'aria-hidden': 'true' }),
  );
  const page = el(
    'div',
    { class: 'letter-paper diary-reader__page diary-writer__page' },
    el('img', { class: 'diary-reader__vine', src: '/img/letter-vine.svg', width: '64', height: '360', alt: '' }),
    el('img', { class: 'diary-reader__roses', src: '/img/letter-roses.svg', width: '170', height: '96', alt: '' }),
    el('label', { class: 'visually-hidden', for: input.id, text: label }),
    viewport,
    signature ? el('span', { class: 'diary-reader__signature', text: signature }) : null,
    el('div', { class: 'diary-reader__measure', 'aria-hidden': 'true' }, mirror),
  );
  const prev = el('button', { type: 'button', class: 'btn btn--icon', 'aria-label': 'Trang trước', onClick: () => look(-1) }, icon('i-chevron-left'));
  const next = el('button', { type: 'button', class: 'btn btn--icon', 'aria-label': 'Trang sau', onClick: () => look(1) }, icon('i-chevron-right'));
  const count = el('span', { class: 'diary-reader__count', 'aria-live': 'polite' });
  const pager = el('div', { class: 'diary-reader__pager' }, prev, count, next);
  const buttons = el('div', { class: 'diary-writer__actions' });
  const form = el(
    'form',
    { class: 'diary-reader diary-writer', novalidate: true, onSubmit },
    note ?? null,
    el(
      'div',
      { class: 'field diary-writer__field' },
      page,
      el(
        'div',
        { class: 'field__footer' },
        el('span', { class: 'field__error' }),
        hint ? el('span', { class: 'field__hint', text: hint }) : null,
        el('span', { class: 'counter' }),
      ),
    ),
    el('div', { class: 'diary-reader__bar' }, pager, buttons),
  );
  setActions(actions);

  let viewPage = 0; // the page on screen
  let lastCaret = -1; // caret position the last time the page followed it
  let running = false;
  let closed = false;
  const resize = new ResizeObserver(() => {
    lastCaret = -1; // the lines wrap differently now: find the caret's page again
    sync();
  });
  const onSelection = () => {
    if (document.activeElement === input) sync();
  };

  const modal = openModal({
    title,
    content: form,
    className: 'modal--diary',
    onClose: () => {
      closed = true;
      resize.disconnect();
      document.removeEventListener('selectionchange', onSelection);
      onClose?.(input.value);
    },
  });
  attachCounter(input);
  for (const type of ['input', 'keyup', 'click', 'focus']) input.addEventListener(type, sync);
  document.addEventListener('selectionchange', onSelection);
  viewport.addEventListener('scroll', snap); // the browser scrolls to the caret; keep whole pages
  form.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      form.requestSubmit();
    }
  });

  input.focus();
  input.setSelectionRange(input.value.length, input.value.length);
  sync();
  document.fonts.ready.then(() => {
    if (closed) return;
    lastCaret = -1;
    sync();
    resize.observe(viewport);
  });

  return {
    dialog: modal.dialog,
    form,
    input,
    close: modal.close,
    text: () => input.value,
    setNote(node) {
      const old = form.firstElementChild.classList.contains('field') ? null : form.firstElementChild;
      if (old) old.replaceWith(node);
      else form.prepend(node);
    },
    setActions,
    /** A refused change: under the letter when it concerns the text; returns the other messages. */
    showErrors(error) {
      return showFieldErrors(form, error);
    },
    clearErrors: () => clearFieldErrors(form),
  };

  // ---------- Actions ----------

  function setActions(list) {
    buttons.replaceChildren(
      ...list.map((action) => {
        const button = el(
          'button',
          {
            type: action.submit ? 'submit' : 'button',
            class: `btn btn--${action.variant}`,
            dataset: action.role ? { role: action.role } : undefined,
            onClick: action.submit ? null : (event) => runAction(action, event.currentTarget),
          },
          icon(action.icon),
          action.label,
        );
        if (action.submit) button.dataset.submitAction = 'true';
        button.action = action;
        return button;
      }),
    );
  }

  function onSubmit(event) {
    event.preventDefault();
    const button = $('[data-submit-action]', buttons);
    if (button) runAction(button.action, button);
  }

  /** One action at a time: both buttons send the same text. */
  async function runAction(action, button) {
    if (running) return;
    running = true;
    clearFieldErrors(form);
    try {
      await action.run(input.value, button);
    } finally {
      running = false;
    }
  }

  // ---------- Pages ----------

  function pitch() {
    return parseFloat(getComputedStyle(input).lineHeight);
  }

  /** Lines on one page, from the viewport's height (CSS --diary-lines). */
  function pageLines() {
    return Math.max(1, Math.round(viewport.clientHeight / pitch()));
  }

  /** The visual line (from 0) of the character at {@code offset}, measured on a copy of the text. */
  function lineOf(offset) {
    mirror.style.width = `${input.clientWidth}px`;
    mirror.replaceChildren(input.value.slice(0, offset), el('span', { text: '​' }));
    return Math.round(mirror.lastChild.offsetTop / pitch());
  }

  function sync() {
    if (closed) return;
    const lines = pageLines();
    // The text box is as tall as its text (whole lines), at least one page.
    input.style.height = 'auto';
    const rows = Math.max(lines, Math.ceil(input.scrollHeight / pitch()));
    input.style.height = `${rows * pitch()}px`;
    const caret = input.selectionEnd;
    if (caret !== lastCaret) {
      lastCaret = caret;
      viewPage = Math.floor(lineOf(caret) / lines);
    }
    show();
  }

  function total() {
    return Math.max(Math.floor(lineOf(input.value.length) / pageLines()) + 1, viewPage + 1);
  }

  /** "Trang trước" / "Trang sau": look at another page without moving the caret. */
  function look(step) {
    const target = viewPage + step;
    if (target < 0 || target >= total()) return;
    viewPage = target;
    show();
  }

  function show() {
    const pages = total();
    viewPage = Math.min(viewPage, pages - 1);
    snap();
    const focused = document.activeElement;
    prev.disabled = viewPage === 0;
    next.disabled = viewPage === pages - 1;
    pager.hidden = pages < 2;
    count.replaceChildren(el('span', { class: 'visually-hidden', text: 'Trang ' }), `${viewPage + 1} / ${pages}`);
    if (focused === prev && prev.disabled && !next.disabled) next.focus();
    if (focused === next && next.disabled && !prev.disabled) prev.focus();
  }

  function snap() {
    const top = viewPage * pageLines() * pitch();
    if (viewport.scrollTop !== top) viewport.scrollTop = top;
  }
}
