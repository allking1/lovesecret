// One notification on the notifications page (notification/notifications.html), SPEC §5.8.
//
//   list.append(el('li', {}, noticeRow(notice, { onOpen })));
//
// The row is a link to the page of the feature the notification is about (NOTICE_TARGETS, by type;
// BR-NT-5: clicking marks it read, then goes there). onOpen(notice, event) runs first: the page marks
// the notification read and then follows the link itself. The text comes from the server, already
// fixed when the notification was made (BR-NT-4), and only enters the page as text.

import { el, icon } from './dom.js';
import { formatRelative } from './format.js';

const SECRET_PAGE = '/secret/secret.html';
const PAIR_PAGE = '/pairing/pair.html';

/** Where each type leads. A type this table does not know yet leads home. */
export const NOTICE_TARGETS = Object.freeze({
  STAR_GIFT_RECEIVED: SECRET_PAGE,
  SECRET_PRICE_CHANGED: SECRET_PAGE,
  SECRET_OPENED: SECRET_PAGE,
  EVENT_REMINDER: '/event/events.html',
  PAIR_REQUEST_RECEIVED: PAIR_PAGE,
  PAIR_REQUEST_DECLINED: PAIR_PAGE,
  PAIR_REQUEST_EXPIRED: PAIR_PAGE,
  PAIR_REQUEST_CANCELLED: PAIR_PAGE,
  PAIR_REQUEST_ACCEPTED: '/',
  BREAKUP_STARTED: '/',
  COUPLE_RESTORED: '/',
  COUPLE_ENDED: '/breakup/archives.html',
});

/**
 * The feature's own picture (DESIGN-SYSTEM §1): gold star, wax seal, calendar, the couple, a letter; a
 * broken heart for a breakup, the couple again for a restore, the wax seal of a Kỷ niệm bundle.
 */
const MOTIFS = Object.freeze({
  STAR_GIFT_RECEIVED: 'star',
  SECRET_PRICE_CHANGED: 'seal',
  SECRET_OPENED: 'seal',
  EVENT_REMINDER: 'i-calendar',
  PAIR_REQUEST_RECEIVED: 'i-envelope',
  PAIR_REQUEST_DECLINED: 'i-envelope',
  PAIR_REQUEST_EXPIRED: 'i-envelope',
  PAIR_REQUEST_CANCELLED: 'i-envelope',
  PAIR_REQUEST_ACCEPTED: 'couple',
  BREAKUP_STARTED: 'i-heart-break',
  COUPLE_RESTORED: 'couple',
  COUPLE_ENDED: 'seal',
});

/** @param {string} type NotificationType */
export function noticeTarget(type) {
  return NOTICE_TARGETS[type] ?? '/';
}

/**
 * @param {{id: number, type: string, content: string, createdAt: string, read: boolean}} notice
 *   NotificationResponse
 * @param {{now?: Date, onOpen?: (notice: object, event: MouseEvent) => void}} [options]
 * @returns {HTMLAnchorElement} a.notice; markRead(link) turns it into a read row
 */
export function noticeRow(notice, { now = new Date(), onOpen } = {}) {
  const motif = MOTIFS[notice.type] ?? 'i-bell';
  const link = el(
    'a',
    {
      class: `notice${notice.read ? '' : ' notice--unread'}`,
      href: noticeTarget(notice.type),
      dataset: { id: String(notice.id) },
      onClick: onOpen ? (event) => onOpen(notice, event) : null,
    },
    el('span', { class: `notice__motif notice__motif--${motif}`, 'aria-hidden': 'true' }, icon(motif)),
    el(
      'span',
      { class: 'notice__body' },
      el('span', { class: 'notice__text' }, notice.read ? null : el('span', { class: 'visually-hidden notice__unread' }, 'Chưa đọc: '), notice.content),
      el('time', { class: 'notice__time', datetime: notice.createdAt }, formatRelative(notice.createdAt, now)),
    ),
    el('span', { class: 'notice__dot', 'aria-hidden': 'true' }),
  );
  return link;
}

/** Show a row as read (after the server marked it). */
export function markRowRead(link) {
  link.classList.remove('notice--unread');
  link.querySelector('.notice__unread')?.remove();
}
