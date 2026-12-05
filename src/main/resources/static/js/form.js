// Form helpers: character counters, server validation errors, busy buttons.
// Markup they expect (see /styleguide.html):
//   <div class="field">
//     <label class="field__label" for="msg">Lời nhắn</label>
//     <textarea class="textarea" id="msg" name="message" data-max="200"></textarea>
//     <div class="field__footer"><span class="field__error" id="msg-error"></span>
//       <span class="counter" aria-live="polite"></span></div>
//   </div>

import { textLength } from './text.js';
import { $, $$, clear, icon } from './dom.js';

/**
 * Keep a ".counter" in sync with a field that has data-max. Length is counted like the backend
 * (trimmed, NFC, code points — js/text.js). Over the limit: counter turns red and the field is
 * marked aria-invalid until it fits again.
 * With data-counter-from="10" the counter stays hidden until at most 10 characters are left, for
 * short fields where a permanent "12/60" is noise (Status postscript).
 * @returns {() => number} recount function (also runs on every input event)
 */
export function attachCounter(field) {
  const max = Number(field.dataset.max);
  const from = Number(field.dataset.counterFrom) || null;
  const counter = $('.counter', field.closest('.field') ?? field.parentElement);
  if (!max || !counter) return () => textLength(field.value);
  // Linked so a screen reader announces "70/60" together with the invalid state.
  if (!counter.id) counter.id = `${field.id || field.name}-count`;
  addDescribedBy(field, counter.id);
  if (from) counter.dataset.from = String(from);

  const update = () => {
    const length = textLength(field.value);
    const over = length > max;
    counter.textContent = `${length}/${max}`;
    counter.classList.toggle('counter--over', over);
    if (from) counter.hidden = max - length > from;
    if (over) {
      field.setAttribute('aria-invalid', 'true');
      field.dataset.overLimit = 'true';
    } else if (field.dataset.overLimit) {
      field.removeAttribute('aria-invalid');
      delete field.dataset.overLimit;
    }
    return length;
  };
  field.addEventListener('input', update);
  update();
  return update;
}

/** attachCounter() on every [data-max] field inside root. */
export function attachCounters(root = document) {
  $$('[data-max]', root).forEach(attachCounter);
}

/**
 * Show a failed API call on a form. ApiError.fields ({name: message}) goes next to the field with
 * that `name`; returns the messages that matched no field (show them in a banner or toast).
 * Focuses the first invalid field so keyboard and screen-reader users land on it.
 * @param {HTMLFormElement} form
 * @param {import('./api.js').ApiError} error
 * @param {{focus?: boolean}} [options] focus: false only for static demos (styleguide)
 * @returns {string[]} messages not attached to a field
 */
export function showFieldErrors(form, error, { focus = true } = {}) {
  clearFieldErrors(form);
  const leftover = [];
  let first = null;
  for (const [name, message] of Object.entries(error?.fields ?? {})) {
    const field = form.elements.namedItem(name);
    const slot = field instanceof Element ? errorSlot(field) : null;
    if (!slot) {
      leftover.push(message);
      continue;
    }
    slot.append(icon('i-alert', { size: 'sm' }), message);
    field.setAttribute('aria-invalid', 'true');
    addDescribedBy(field, slot.id);
    first ??= field;
  }
  // A group named by its <fieldset> (js/date-input.js) is not focusable itself: focus its first box.
  if (focus) (first instanceof HTMLFieldSetElement ? $('input', first) : first)?.focus();
  if (!error?.fields && error?.message) leftover.push(error.message);
  return leftover;
}

/** Remove messages added by showFieldErrors(). */
export function clearFieldErrors(form) {
  $$('.field__error', form).forEach((slot) => clear(slot));
  $$('[aria-invalid="true"]', form).forEach((field) => {
    if (!field.dataset.overLimit) field.removeAttribute('aria-invalid');
  });
}

/**
 * Wire every ".password-field__toggle" inside root: switches its input between hidden and shown
 * text, swaps the eye icon and keeps aria-label / aria-pressed in step (markup: /styleguide.html).
 */
export function attachPasswordToggles(root = document) {
  for (const toggle of $$('.password-field__toggle', root)) {
    const input = $('input', toggle.closest('.password-field'));
    if (!input) continue;
    const render = () => {
      const shown = input.type === 'text';
      toggle.setAttribute('aria-pressed', String(shown));
      toggle.setAttribute('aria-label', shown ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
      toggle.replaceChildren(icon(shown ? 'i-eye-off' : 'i-eye'));
    };
    toggle.addEventListener('click', () => {
      input.type = input.type === 'password' ? 'text' : 'password';
      render();
    });
    render();
  }
}

/** Put every password field of the form back to hidden (after a successful submit). */
export function hidePasswords(form) {
  for (const input of $$('.password-field input', form)) {
    if (input.type === 'text') $('.password-field__toggle', input.closest('.password-field'))?.click();
  }
}

/**
 * Mark a button as working (disabled + spinner) while a request runs, then restore it.
 *   await withBusy(button, 'Đang lưu', () => api('POST', '/api/diary', body));
 */
export async function withBusy(button, busyLabel, task) {
  const label = button.textContent;
  const children = [...button.childNodes];
  button.disabled = true;
  button.setAttribute('aria-busy', 'true');
  button.textContent = busyLabel;
  try {
    return await task();
  } finally {
    button.replaceChildren(...children);
    if (!button.textContent) button.textContent = label;
    button.disabled = false;
    button.removeAttribute('aria-busy');
  }
}

function errorSlot(field) {
  const box = field.closest('.field');
  if (!box) return null;
  let slot = $('.field__error', box);
  if (!slot) return null;
  if (!slot.id) slot.id = `${field.id || field.name}-error`;
  return slot;
}

function addDescribedBy(field, id) {
  const ids = new Set((field.getAttribute('aria-describedby') ?? '').split(/\s+/).filter(Boolean));
  ids.add(id);
  field.setAttribute('aria-describedby', [...ids].join(' '));
}
