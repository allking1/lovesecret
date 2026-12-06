// Modal for reading one thing in full: a star gift (slice 7), a Secret (slice 8). Built on the native
// <dialog> + showModal(), which already keeps focus inside, closes on Esc and puts the page behind
// in the top layer's ::backdrop (blurred by .modal::backdrop). On top of that:
// - a click on the backdrop closes it, as does the close button (i-close, with an aria-label);
// - the page behind does not scroll while it is open (CSS: :root:has(.modal[open]));
// - closing plays a short exit, then focus goes back to whatever opened it.
//
//   const modal = openModal({ title: 'Lan tặng bạn', content: el('div', …) });
//   modal.close();
//
// Content only ever arrives as nodes built with el(): user data stays text.

import { el, icon } from './dom.js';

/** The exit lasts --duration-fast (150 ms); close anyway if no animationend arrives (hidden tab). */
const CLOSE_FALLBACK_MS = 300;

let counter = 0;

/**
 * @param {object} options
 * @param {string} options.title heading of the modal, also its accessible name
 * @param {Node|Node[]} options.content body, built with el()
 * @param {string} [options.className] extra class on the <dialog>, e.g. 'modal--gift'
 * @param {string} [options.closeLabel] accessible name of the close button
 * @param {boolean} [options.titleHidden] the heading only names the modal for screen readers (a Secret: its
 *   title is already on the letter)
 * @param {() => void} [options.onClose] called once the modal is gone
 * @returns {{dialog: HTMLDialogElement, close: () => void}}
 */
export function openModal({ title, content, className, closeLabel = 'Đóng', titleHidden = false, onClose }) {
  const id = `modal-${++counter}`;
  const opener = document.activeElement;
  const closeButton = el(
    'button',
    { type: 'button', class: 'btn btn--quiet btn--icon modal__close', 'aria-label': closeLabel },
    icon('i-close'),
  );
  const dialog = el(
    'dialog',
    { class: ['modal', className].filter(Boolean).join(' '), 'aria-labelledby': `${id}-title` },
    el('div', { class: 'modal__header' }, el('h2', { class: titleHidden ? 'modal__title visually-hidden' : 'modal__title', id: `${id}-title`, text: title }), closeButton),
    el('div', { class: 'modal__body' }, content),
  );

  let closing = false;
  let pressedOnBackdrop = false;

  function close() {
    if (closing || !dialog.open) return;
    closing = true;
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return dialog.close();
    dialog.classList.add('modal--closing');
    const fallback = setTimeout(() => dialog.close(), CLOSE_FALLBACK_MS);
    dialog.addEventListener('animationend', (event) => {
      if (event.target !== dialog || event.pseudoElement || event.animationName !== 'modal-out') return;
      clearTimeout(fallback);
      dialog.close();
    });
  }

  // Esc: play the exit instead of vanishing. (If the browser closes it anyway, 'close' still cleans up.)
  dialog.addEventListener('cancel', (event) => {
    event.preventDefault();
    close();
  });
  // The body fills the dialog, so a click whose target is the dialog itself landed on the backdrop.
  // Both press and release must be there: a text selection dragged out of the modal must not close it.
  dialog.addEventListener('pointerdown', (event) => {
    pressedOnBackdrop = event.target === dialog;
  });
  dialog.addEventListener('click', (event) => {
    if (pressedOnBackdrop && event.target === dialog) close();
    pressedOnBackdrop = false;
  });
  closeButton.addEventListener('click', close);
  dialog.addEventListener('close', () => {
    dialog.remove();
    if (opener instanceof HTMLElement && opener.isConnected) opener.focus();
    onClose?.();
  });

  document.body.append(dialog);
  dialog.showModal();
  closeButton.focus();
  return { dialog, close };
}
