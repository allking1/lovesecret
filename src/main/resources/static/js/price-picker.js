// The price of a Secret (BR-SC-2): a small star stamp showing the price next to a stepper whose number
// can also be typed (up to 1000 stars a tap at a time would be too slow). Used under the letter of the
// Secret writer and in the small "Niêm phong" / "Đổi giá" modal.
//
//   const picker = pricePicker({ value: 10, onChange: (price) => … });
//   form.append(picker.node);          // the input is name="price": server errors land under it
//   picker.value();                    // whole number from 1 to SECRET_MAX_PRICE
//
//   const done = await openPriceModal({ title: 'Đổi giá', value: 15, current: 15,
//     label: (price) => `Đổi thành ${price} sao`, run: (price, button) => … });

import { el, icon } from './dom.js';
import { clearFieldErrors } from './form.js';
import { openModal } from './modal.js';

/** limits.secret-max-price on the server (BR-SC-2). Only bounds the stepper: the server decides. */
export const SECRET_MAX_PRICE = 1000;
/** BR-SC-15: a new Secret starts at this price. */
export const DEFAULT_PRICE = 10;

let sequence = 0;

/**
 * @param {{value?: number, onChange?: (price: number) => void}} [options]
 * @returns {{node: HTMLElement, input: HTMLInputElement, value: () => number, set: (price: number) => void}}
 */
export function pricePicker({ value = DEFAULT_PRICE, onChange } = {}) {
  const id = `price-${++sequence}`;
  const stampValue = el('span', { class: 'stamp__value', 'aria-hidden': 'true' });
  const stamp = el(
    'span',
    { class: 'stamp stamp--xs', 'aria-hidden': 'true' },
    el(
      'span',
      { class: 'stamp__inner' },
      sprite('sprig', 'stamp__sprig'),
      stampValue,
      sprite('star', 'stamp__icon'),
    ),
  );
  const input = el('input', {
    class: 'stepper__input',
    id,
    name: 'price',
    type: 'text',
    inputmode: 'numeric',
    autocomplete: 'off',
    'aria-label': 'Giá mở, số sao',
  });
  const down = el('button', { type: 'button', class: 'stepper__btn', 'aria-label': 'Bớt một sao', onClick: () => set(current - 1) }, icon('i-minus'));
  const up = el('button', { type: 'button', class: 'stepper__btn', 'aria-label': 'Thêm một sao', onClick: () => set(current + 1) }, icon('i-plus'));
  const node = el(
    'div',
    { class: 'field price-picker__field' },
    el('div', { class: 'price-picker' }, stamp, el('div', { class: 'stepper', role: 'group', 'aria-label': 'Giá mở' }, down, input, up)),
    el('div', { class: 'field__footer' }, el('span', { class: 'field__error' })),
  );

  let current = 0;
  input.addEventListener('input', () => {
    const digits = input.value.replace(/\D/g, '').slice(0, 4);
    if (digits !== input.value) input.value = digits;
    if (digits) show(clamp(Number(digits)), { keepText: true });
  });
  input.addEventListener('blur', () => set(current));
  input.addEventListener('keydown', (event) => {
    if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
      event.preventDefault();
      set(current + (event.key === 'ArrowUp' ? 1 : -1));
    }
  });
  set(value);

  return { node, input, value: () => current, set };

  function set(price) {
    show(clamp(price));
  }

  function show(price, { keepText = false } = {}) {
    const changed = price !== current;
    current = price;
    if (!keepText) input.value = String(price);
    stampValue.textContent = String(price);
    down.disabled = price <= 1;
    up.disabled = price >= SECRET_MAX_PRICE;
    if (changed) onChange?.(price);
  }
}

/**
 * The small modal of "Niêm phong" (seal a PRIVATE Secret) and "Đổi giá" (BR-SC-2, BR-SC-4).
 * @param {{
 *   title: string,
 *   value: number,                       // starting price
 *   current?: number,                    // the price it has now: choosing it again does nothing
 *   label: (price: number) => string,    // the button: "Niêm phong với 15 sao", "Đổi thành 20 sao"
 *   run: (price: number, button: HTMLButtonElement, form: HTMLFormElement) => Promise<boolean>,  // true: close
 * }} options
 * @returns {{dialog: HTMLDialogElement, close: () => void}}
 */
export function openPriceModal({ title, value, current, label, run }) {
  const button = el('button', { type: 'submit', class: 'btn btn--primary' });
  const picker = pricePicker({ value, onChange: render });
  const form = el(
    'form',
    { class: 'price-form', novalidate: true, onSubmit },
    picker.node,
    el('div', { class: 'cluster cluster--end' }, button),
  );
  let running = false;
  render(picker.value());
  const modal = openModal({ title, content: form, className: 'modal--price' });
  picker.input.focus();
  picker.input.select();
  return modal;

  /** The same price as now changes nothing (BR-SC-4): the button says to choose another. */
  function render(price) {
    const same = price === current;
    button.disabled = same;
    button.replaceChildren(same ? 'Chọn giá khác' : label(price));
  }

  async function onSubmit(event) {
    event.preventDefault();
    if (running || button.disabled) return;
    running = true;
    clearFieldErrors(form);
    try {
      if (await run(picker.value(), button, form)) modal.close();
    } finally {
      running = false;
    }
  }
}

function sprite(name, className) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('class', className);
  svg.setAttribute('aria-hidden', 'true');
  const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
  use.setAttribute('href', `/img/icons.svg#${name}`);
  svg.append(use);
  return svg;
}

function clamp(price) {
  return Math.min(Math.max(1, Math.round(price) || 1), SECRET_MAX_PRICE);
}
