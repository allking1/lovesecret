// Reads one diary page (SPEC §5.3) or a saved copy (§5.9) in full, in a modal, as a letter: the
// text is laid out on pages of a fixed number of ruled lines (--diary-lines in CSS) and the reader
// turns them with "Trang trước" / "Trang sau", the arrow keys, or a horizontal swipe.
//
//   const reader = openDiaryReader(entry, { now, action: () => saveButton, privateNote: true });
//   reader.close();
//
// Pages are cut by measuring the real layout, not by counting characters (Vietnamese letters differ
// in width): a hidden copy of the page body, as wide as the real one, is filled with longer and
// longer slices of the text until it no longer fits. Cuts fall on a space or a line break when there
// is one (otherwise inside a word too long for a line), never inside a grapheme (a letter and its
// accents stay together). The whitespace at a cut is left out, so a page never starts blank. When
// the modal changes width, the text is cut again and the reader stays where they were reading.
//
// An opened Secret (SPEC §5.6) is read on the same letter, with the cracked wax seal pinned on top, its
// title handwritten on the first page and a line under the letter ("Mở ngày 06/12").
//
// The modal shows a snapshot of the entry taken when it opened. User text only enters through el().

import { el, icon } from './dom.js';
import { formatLetterDay, formatTime } from './format.js';
import { openModal } from './modal.js';

/** A horizontal swipe at least this long (and clearly more horizontal than vertical) turns the page. */
const SWIPE_MIN_PX = 50;
const WHITESPACE = /\s/;

/**
 * @param {object} entry a DiaryEntryResponse or a SavedItemResponse (with `title` for a Secret)
 * @param {{
 *   now?: string,                 // server time (the year is shown when it is not this year)
 *   action?: () => Node|null,     // the button under the page (Lưu / Đã lưu / Bỏ lưu), or none
 *   privateNote?: boolean,        // the caller's own EDITABLE or DRAFT page: "Chỉ mình bạn thấy"
 *   secret?: boolean,             // an opened Secret: cracked seal on the letter, modal named by its title
 *   signature?: string,           // instead of "Bạn" / the author's name
 *   note?: string,                // one line under the letter, left of the buttons ("Mở ngày 06/12")
 * }} [options]
 * @returns {{dialog: HTMLDialogElement, close: () => void}}
 */
export function openDiaryReader(entry, { now, action, privateNote = false, secret = false, signature: signedBy, note } = {}) {
  const content = entry.content;
  const written = entry.writtenAt;
  const title = secret
    ? entry.title || 'Bí mật'
    : `${formatLetterDay(written, now ? new Date(now) : new Date())}, ${formatTime(written)}`;

  const text = el('div', { class: 'diary-reader__text' });
  const measured = el('div', { class: 'diary-reader__text' });
  const signature = el('span', { class: 'diary-reader__signature', text: signedBy ?? (entry.mine ? 'Bạn' : entry.authorName) });
  // A letter: lace on top and bottom (CSS), a leafy sprig up the right edge, roses in the bottom
  // right corner and, on the last page, the signature in the bottom left corner facing them.
  const page = el(
    'div',
    { class: secret ? 'letter-paper diary-reader__page diary-reader__page--secret' : 'letter-paper diary-reader__page' },
    secret ? el('img', { class: 'diary-reader__seal', src: '/img/seal-broken.svg', width: '76', height: '70', alt: '' }) : null,
    el('img', { class: 'diary-reader__vine', src: '/img/letter-vine.svg', width: '64', height: '360', alt: '' }),
    el('img', { class: 'diary-reader__roses', src: '/img/letter-roses.svg', width: '170', height: '96', alt: '' }),
    text,
    signature,
    el('div', { class: 'diary-reader__measure', 'aria-hidden': 'true' }, measured),
  );
  const prev = el('button', { type: 'button', class: 'btn btn--icon', 'aria-label': 'Trang trước', onClick: () => turn(-1) }, icon('i-chevron-left'));
  const next = el('button', { type: 'button', class: 'btn btn--icon', 'aria-label': 'Trang sau', onClick: () => turn(1) }, icon('i-chevron-right'));
  const count = el('span', { class: 'diary-reader__count', 'aria-live': 'polite' });
  const pager = el('div', { class: 'diary-reader__pager', hidden: true }, prev, count, next);
  const button = action?.() ?? null;
  const noteLine = note ? el('span', { class: 'diary-reader__note', text: note }) : null;
  // With a note: the note on the left, pages and the button on the right.
  const bar = el('div', { class: 'diary-reader__bar' }, ...(noteLine ? [noteLine, pager, button] : [button, pager]));

  const reader = el(
    'div',
    { class: 'diary-reader' },
    privateNote ? el('span', { class: 'badge' }, icon('i-eye-off', { size: 'sm' }), 'Chỉ mình bạn thấy') : null,
    page,
    bar,
  );

  /** [{start, end}] of each page, as indexes into `content`. */
  let pages = [{ start: 0, end: content.length }];
  let index = 0;
  let width = 0;
  let swipe = null; // {x, y} where a touch on the page started
  const resize = new ResizeObserver(() => {
    if (text.clientWidth === width) return;
    const at = pages[index].start;
    layout();
    show(pageAt(at));
  });

  const modal = openModal({ title, content: reader, className: 'modal--diary', titleHidden: secret, onClose: () => resize.disconnect() });
  modal.dialog.addEventListener('keydown', onKey);
  page.addEventListener('pointerdown', onPointerDown);
  page.addEventListener('pointerup', onPointerUp);
  page.addEventListener('pointercancel', () => (swipe = null));

  // The page is cut once the fonts are in: a fallback font would wrap the lines differently.
  show(0);
  document.fonts.ready.then(() => {
    if (!modal.dialog.isConnected) return;
    layout();
    show(0);
    resize.observe(text);
  });

  return { dialog: modal.dialog, close: modal.close };

  // ---------- Pages ----------

  function layout() {
    width = text.clientWidth;
    measured.style.width = `${width}px`;
    pages = paginate();
  }

  function paginate() {
    const pitch = parseFloat(getComputedStyle(text).lineHeight);
    const limit = Math.round(text.clientHeight / pitch) * pitch + 0.5;
    const bounds = graphemeBounds(content);
    const last = bounds.length - 1;
    const result = [];
    let from = 0; // index into bounds
    do {
      const first = result.length === 0;
      const fits = (to) => {
        measured.replaceChildren(...body(first, content.slice(bounds[from], bounds[to])));
        return measured.offsetHeight <= limit;
      };
      // The longest slice that fits; at least one grapheme, so the loop always moves on.
      let lo = Math.min(from + 1, last);
      let hi = last;
      if (fits(lo)) {
        while (lo < hi) {
          const mid = Math.ceil((lo + hi) / 2);
          if (fits(mid)) lo = mid;
          else hi = mid - 1;
        }
      }
      const cut = lo === last ? content.length : cutAt(bounds, from, lo);
      // Whitespace on both sides of the cut is left out: no blank line at the foot or the top.
      let end = cut;
      while (end > bounds[from] + 1 && WHITESPACE.test(content[end - 1])) end--;
      result.push({ start: bounds[from], end });
      let resume = cut;
      while (resume < content.length && WHITESPACE.test(content[resume])) resume++;
      from = indexOf(bounds, resume);
    } while (from < last);
    return result;
  }

  /** End of a page that fits up to bounds[to]: before the last space or line break, if there is one. */
  function cutAt(bounds, from, to) {
    for (let i = to; i > from; i--) {
      if (WHITESPACE.test(content[bounds[i]])) return bounds[i];
    }
    return bounds[to];
  }

  function body(first, slice) {
    return [first && entry.title ? el('h3', { class: 'diary-reader__title', text: entry.title }) : null, el('p', { class: 'diary-reader__body', text: slice })].filter(Boolean);
  }

  /** The page that holds the character at `position`. */
  function pageAt(position) {
    const found = pages.findLastIndex((p) => p.start <= position);
    return Math.max(found, 0);
  }

  function show(target, direction = 0) {
    const focused = document.activeElement;
    index = Math.min(Math.max(target, 0), pages.length - 1);
    const { start, end } = pages[index];
    text.replaceChildren(...body(index === 0, content.slice(start, end)));
    signature.hidden = index !== pages.length - 1;
    pager.hidden = pages.length < 2;
    bar.hidden = !button && !noteLine && pager.hidden;
    prev.disabled = index === 0;
    next.disabled = index === pages.length - 1;
    count.replaceChildren(el('span', { class: 'visually-hidden', text: 'Trang ' }), `${index + 1} / ${pages.length}`);
    // A button that just became disabled loses the focus: hand it to the other one.
    if (focused === prev && prev.disabled && !next.disabled) next.focus();
    if (focused === next && next.disabled && !prev.disabled) prev.focus();
    if (direction) play(direction > 0 ? 'diary-reader__page--next' : 'diary-reader__page--prev');
  }

  function turn(step) {
    const target = index + step;
    if (target < 0 || target >= pages.length) return;
    show(target, step);
  }

  function play(className) {
    page.classList.remove('diary-reader__page--next', 'diary-reader__page--prev');
    void page.offsetWidth; // restart the animation when turning quickly
    page.classList.add(className);
  }

  // ---------- Keys and swipes ----------

  function onKey(event) {
    if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return;
    if (event.key === 'ArrowRight') turn(1);
    else if (event.key === 'ArrowLeft') turn(-1);
    else return;
    event.preventDefault();
  }

  function onPointerDown(event) {
    swipe = event.pointerType === 'mouse' ? null : { x: event.clientX, y: event.clientY };
  }

  function onPointerUp(event) {
    if (!swipe) return;
    const dx = event.clientX - swipe.x;
    const dy = event.clientY - swipe.y;
    swipe = null;
    if (Math.abs(dx) >= SWIPE_MIN_PX && Math.abs(dx) > 1.5 * Math.abs(dy)) turn(dx < 0 ? 1 : -1);
  }
}

/** Indexes in `text` where a grapheme starts, plus text.length. */
function graphemeBounds(text) {
  const bounds = [];
  if (typeof Intl.Segmenter === 'function') {
    for (const { index } of new Intl.Segmenter('vi', { granularity: 'grapheme' }).segment(text)) bounds.push(index);
  } else {
    for (let i = 0; i < text.length; i++) {
      const code = text.charCodeAt(i);
      if (i > 0 && code >= 0xdc00 && code <= 0xdfff) continue; // second half of a surrogate pair
      bounds.push(i);
    }
  }
  bounds.push(text.length);
  return bounds;
}

/** Position of `value` in the sorted `bounds` (it is always one of them, or text.length). */
function indexOf(bounds, value) {
  let lo = 0;
  let hi = bounds.length - 1;
  while (lo < hi) {
    const mid = (lo + hi) >> 1;
    if (bounds[mid] < value) lo = mid + 1;
    else hi = mid;
  }
  return lo;
}
