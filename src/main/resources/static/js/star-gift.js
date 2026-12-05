// A star gift (SPEC 5.5) on screen: one row of the history, and the letter it opens in a modal.
// Shared by the "Bí mật" page and the home summary. Every number and the direction come from the
// server (StarGiftResponse {id, direction: RECEIVED|GIVEN, amount, message, createdAt}).

import { el, icon } from './dom.js';
import { formatLetterDate } from './format.js';
import { openModal } from './modal.js';

/**
 * One row: gold star + the number, the message cut to two lines, when. A button that opens the letter,
 * unless `onOpen` is left out (then a plain block).
 * @param {object} gift StarGiftResponse
 * @param {{onOpen?: (gift: object, row: HTMLElement) => void}} [options]
 */
export function giftRow(gift, { onOpen } = {}) {
  const children = [
    el(
      'span',
      { class: 'gift__stars' },
      icon('star'),
      el('span', { text: String(gift.amount) }),
      el('span', { class: 'visually-hidden', text: ' sao' }),
    ),
    el(
      'span',
      { class: 'gift__body' },
      el('span', { class: 'gift__message', text: gift.message }),
      el('time', { class: 'gift__when', datetime: gift.createdAt, text: formatLetterDate(gift.createdAt) }),
    ),
  ];
  if (!onOpen) return el('div', { class: 'gift' }, children);
  const row = el('button', { type: 'button', class: 'gift', 'aria-haspopup': 'dialog' }, children);
  row.addEventListener('click', () => onOpen(gift, row));
  return row;
}

/**
 * The gift in full, as a letter: as many gold stars as were given, the whole message, the giver's
 * name signed under it and the date.
 * @param {object} gift StarGiftResponse
 * @param {{me: string, partner: string}} names display names of the caller and of the partner
 */
export function openGiftLetter(gift, { me, partner }) {
  const received = gift.direction === 'RECEIVED';
  const stars = Array.from({ length: gift.amount }, () => icon('star'));
  return openModal({
    title: received ? `${partner} tặng bạn` : `Bạn tặng ${partner}`,
    className: 'modal--gift',
    content: el(
      'div',
      { class: 'gift-letter' },
      el('div', { class: 'gift-letter__stars', role: 'img', 'aria-label': `${gift.amount} sao` }, stars),
      el('p', { class: 'gift-letter__message', text: gift.message }),
      el(
        'div',
        { class: 'gift-letter__footer' },
        el('span', { class: 'gift-letter__signature', text: received ? partner : me }),
        el('time', { class: 'gift-letter__when', datetime: gift.createdAt, text: formatLetterDate(gift.createdAt) }),
      ),
    ),
  });
}
