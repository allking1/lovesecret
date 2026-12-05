// A calendar date typed as three boxes: day / month / year (the event origin date, BR-EV-8).
//
//   <fieldset class="field date-input" name="originDate">
//     <legend class="field__label">Ngày gốc</legend>
//     <div class="date-input__box">
//       <input class="date-input__part" data-part="day" aria-label="Ngày" placeholder="dd">
//       <span class="date-input__slash" aria-hidden="true">/</span>
//       <input class="date-input__part" data-part="month" aria-label="Tháng" placeholder="mm">
//       <span class="date-input__slash" aria-hidden="true">/</span>
//       <input class="date-input__part" data-part="year" aria-label="Năm" placeholder="yyyy">
//     </div>
//     <div class="field__footer"><span class="field__error"></span></div>
//   </fieldset>
//   const date = mountDateInput(fieldset);   // or createDateInput({id}) builds the markup too
//   date.value();   // {iso: "2000-02-14"} · {iso: null} when all empty · {error: "…"} when not a real date
//   date.set('2000-02-14');
//
// The fieldset carries the field name, so showFieldErrors(form, error) puts the server's
// fields.originDate under the whole group and focuses the first box.
//
// While typing: digits only, the next box gets focus once a box is full (a day starting with 4–9 or
// a month starting with 2–9 is complete at once), "/", "." , "-" or space jumps to the next box,
// Backspace in an empty box goes back. Pasting "14/02/2000", "14.2.2000", "2000-02-14" or
// "14022000" into any box fills all three. Whether the date is in range (from 1900, not after today)
// is the server's call: it knows today in Asia/Ho_Chi_Minh.

import { el } from './dom.js';

const PARTS = [
  { part: 'day', label: 'Ngày', placeholder: 'dd', length: 2, completeAbove: 3 },
  { part: 'month', label: 'Tháng', placeholder: 'mm', length: 2, completeAbove: 1 },
  { part: 'year', label: 'Năm', placeholder: 'yyyy', length: 4, completeAbove: Infinity },
];
const SEPARATOR_KEYS = new Set(['/', '.', '-', ' ']);

/**
 * Build the markup above and mount it.
 * @param {{id: string, legend?: string, name?: string}} options
 */
export function createDateInput({ id, legend = 'Ngày gốc', name = 'originDate' }) {
  const box = el('div', { class: 'date-input__box' });
  PARTS.forEach((p, i) => {
    if (i > 0) box.append(el('span', { class: 'date-input__slash', 'aria-hidden': 'true' }, '/'));
    box.append(
      el('input', {
        class: 'date-input__part',
        id: `${id}-${p.part}`,
        'data-part': p.part,
        'aria-label': p.label,
        placeholder: p.placeholder,
      }),
    );
  });
  const node = el(
    'fieldset',
    { class: 'field date-input', id, name },
    el('legend', { class: 'field__label' }, legend),
    box,
    el('div', { class: 'field__footer' }, el('span', { class: 'field__error' })),
  );
  return { node, ...mountDateInput(node) };
}

/**
 * @param {HTMLFieldSetElement} fieldset a .date-input
 * @returns {{value: () => {iso?: string|null, error?: string}, set: (iso: string|null) => void, focus: () => void}}
 */
export function mountDateInput(fieldset) {
  const inputs = PARTS.map((p) => fieldset.querySelector(`[data-part="${p.part}"]`));

  inputs.forEach((input, i) => {
    const { length } = PARTS[i];
    input.setAttribute('inputmode', 'numeric');
    input.setAttribute('autocomplete', 'off');
    input.setAttribute('size', String(length));

    // Text can arrive several characters at once (phone keyboards, autofill, "5/3" typed fast):
    // fill() keeps what belongs in this box and hands the rest to the next one.
    input.addEventListener('input', () => fill(i, input.value));

    input.addEventListener('keydown', (event) => {
      const atStart = input.selectionStart === 0 && input.selectionEnd === 0;
      const atEnd = input.selectionStart === input.value.length;
      if (SEPARATOR_KEYS.has(event.key)) {
        event.preventDefault();
        if (input.value && i < inputs.length - 1) {
          if (input.value.length < length && i < 2) input.value = input.value.padStart(length, '0');
          moveTo(i + 1);
        }
      } else if (event.key === 'Backspace' && atStart && i > 0) {
        event.preventDefault();
        const previous = inputs[i - 1];
        previous.value = previous.value.slice(0, -1);
        moveTo(i - 1, { caretAtEnd: true });
      } else if (event.key === 'ArrowLeft' && atStart && i > 0) {
        event.preventDefault();
        moveTo(i - 1, { caretAtEnd: true });
      } else if (event.key === 'ArrowRight' && atEnd && i < inputs.length - 1) {
        event.preventDefault();
        moveTo(i + 1, { caretAtEnd: false });
      }
    });

    input.addEventListener('paste', (event) => {
      const parts = splitPasted(event.clipboardData?.getData('text') ?? '');
      if (!parts) return;
      event.preventDefault();
      inputs.forEach((box, j) => {
        box.value = parts[j];
      });
      inputs[2].focus();
    });
  });

  /** Put the leading digits of `text` in box i; after a full box or a separator the rest goes on. */
  function fill(i, text) {
    const { length, completeAbove } = PARTS[i];
    const [, lead, separator = '', tail] = text.match(/^(\d*)(\D*)([\s\S]*)$/);
    let digits = lead.slice(0, length);
    const rest = lead.slice(length) + (lead.length > length ? separator : '') + tail;
    let ended = digits.length === length || (separator !== '' && digits !== '');
    if (digits.length === 1 && i < 2 && (ended || Number(digits) > completeAbove)) {
      digits = `0${digits}`;
      ended = true;
    }
    inputs[i].value = digits;
    if (!ended || i === inputs.length - 1) return;
    if (rest.replace(/\D/g, '') === '') return moveTo(i + 1);
    inputs[i + 1].focus();
    fill(i + 1, rest);
  }

  function moveTo(index, { caretAtEnd } = {}) {
    const target = inputs[index];
    target.focus();
    if (caretAtEnd === undefined) target.select();
    else {
      const caret = caretAtEnd ? target.value.length : 0;
      target.setSelectionRange(caret, caret);
    }
  }

  return {
    value() {
      const [d, m, y] = inputs.map((input) => input.value.trim());
      if (!d && !m && !y) return { iso: null };
      if (!d || !m || y.length !== 4) {
        return { error: 'Điền đủ ngày, tháng và năm (năm có 4 chữ số), ví dụ 14/02/2020.' };
      }
      const iso = `${y}-${m.padStart(2, '0')}-${d.padStart(2, '0')}`;
      return isRealDate(iso)
        ? { iso }
        : { error: `Ngày ${d.padStart(2, '0')}/${m.padStart(2, '0')}/${y} không có thật. Xem lại ngày và tháng.` };
    },
    set(iso) {
      const [y, m, d] = iso ? String(iso).split('-') : ['', '', ''];
      [d, m, y].forEach((v, j) => {
        inputs[j].value = v;
      });
    },
    focus() {
      inputs[0].focus();
    },
  };
}

/** "14/02/2000", "14.2.2000", "14 02 2000", "2000-02-14", "14022000" → ["14", "02", "2000"]. */
function splitPasted(text) {
  const t = text.trim();
  let m = t.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/);
  if (m) return [m[3], m[2], m[1]].map(pad2);
  m = t.match(/^(\d{1,2})\D+(\d{1,2})\D+(\d{4})$/) ?? t.match(/^(\d{2})(\d{2})(\d{4})$/);
  return m ? [m[1], m[2], m[3]].map(pad2) : null;
}

const pad2 = (v) => (v.length === 1 ? `0${v}` : v);

function isRealDate(iso) {
  const [y, m, d] = iso.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
}
