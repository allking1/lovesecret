// Confirmation dialog built on the native <dialog> (focus trap, Esc to cancel, backdrop for free).
//   if (await confirmDialog({ title: 'Bỏ lưu trang này?', message: '…', confirmLabel: 'Bỏ lưu',
//                             danger: true, confirmIcon: 'i-trash' })) { … }

import { el, icon } from './dom.js';

let counter = 0;

/**
 * @param {object} options
 * @param {string} options.title
 * @param {string} options.message
 * @param {string} [options.confirmLabel] says exactly what happens, e.g. "Bỏ lưu"
 * @param {string} [options.cancelLabel]
 * @param {boolean} [options.danger] destructive action: red button, focus starts on Cancel
 * @param {string} [options.confirmIcon] sprite symbol id
 * @returns {Promise<boolean>} true when confirmed
 */
export function confirmDialog({
  title,
  message,
  confirmLabel = 'Đồng ý',
  cancelLabel = 'Hủy',
  danger = false,
  confirmIcon,
}) {
  return new Promise((resolve) => {
    const id = `dialog-${++counter}`;
    const opener = document.activeElement;

    const cancel = el('button', { type: 'button', class: 'btn btn--quiet' }, cancelLabel);
    const confirm = el(
      'button',
      { type: 'button', class: danger ? 'btn btn--danger' : 'btn btn--primary' },
      confirmIcon && icon(confirmIcon),
      confirmLabel,
    );
    const dialog = el(
      'dialog',
      { class: 'dialog', 'aria-labelledby': `${id}-title`, 'aria-describedby': `${id}-message` },
      el('h2', { class: 'dialog__title', id: `${id}-title`, text: title }),
      el('p', { id: `${id}-message`, text: message }),
      el('div', { class: 'dialog__actions' }, cancel, confirm),
    );

    cancel.addEventListener('click', () => dialog.close('cancel'));
    confirm.addEventListener('click', () => dialog.close('confirm'));
    dialog.addEventListener('close', () => {
      resolve(dialog.returnValue === 'confirm');
      dialog.remove();
      if (opener instanceof HTMLElement) opener.focus();
    });

    document.body.append(dialog);
    dialog.showModal();
    (danger ? cancel : confirm).focus();
  });
}
