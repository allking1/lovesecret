// What an event shows (BR-EV-10), shared by event/events.html and the home page summary: the postmark
// with the time already passed, the name, the origin date and the line about the next milestone.
// Every number comes from the server (it counts days in Asia/Ho_Chi_Minh); this only words them.
//
//   eventMilestone(event, {id: 'event-7-name'})  → <div class="milestone"> postmark + .event-card__body
//   nextMilestoneText(event)                     → "Còn 88 ngày nữa là tròn 500 ngày"
//
// "Today" is nextMilestone.daysUntil === 0, never the postmark: a birthday whose origin is today has
// passed 0 days but its first birthday is a year away.

import { el, icon } from './dom.js';
import { formatLocalDate, formatNumber } from './format.js';

export const COUNT_TYPES = [
  { value: 'DAY', label: 'Ngày' },
  { value: 'MONTH', label: 'Tháng' },
  { value: 'YEAR', label: 'Năm' },
  { value: 'BIRTHDAY', label: 'Sinh nhật' },
];

const UNIT = { DAY: 'ngày', MONTH: 'tháng', YEAR: 'năm' };

/** The milestone is today: the line becomes a gift badge. */
export function isMilestoneToday(event) {
  return event.nextMilestone.daysUntil === 0;
}

/** The line under the name, per the BR-EV-10 table (plus "Ngày mai" the day before). */
export function nextMilestoneText(event) {
  const { date, ordinal, daysUntil } = event.nextMilestone;
  if (event.countType === 'BIRTHDAY') {
    if (daysUntil === 0) return 'Hôm nay là sinh nhật';
    if (daysUntil === 1) return 'Ngày mai là sinh nhật';
    return `Sinh nhật vào ngày ${formatLocalDate(date)}, còn ${formatNumber(daysUntil)} ngày`;
  }
  const reached = `tròn ${formatNumber(ordinal)} ${UNIT[event.countType]}`;
  if (daysUntil === 0) return `Hôm nay ${reached}`;
  if (daysUntil === 1) return `Ngày mai ${reached}`;
  return `Còn ${formatNumber(daysUntil)} ngày nữa là ${reached}`;
}

/**
 * @param {{name: string, originDate: string, countType: string, elapsed: {value: number, unit: string},
 *   nextMilestone: {date: string, ordinal: number, daysUntil: number}}} event an EventResponse
 * @param {{id?: string, heading?: string}} [options] id of the name (for aria-labelledby), heading tag
 */
export function eventMilestone(event, { id, heading = 'h3' } = {}) {
  const today = isMilestoneToday(event);
  const birthdayToday = today && event.countType === 'BIRTHDAY';
  const postmark = el(
    'div',
    { class: birthdayToday ? 'postmark postmark--today' : 'postmark' },
    el(
      'div',
      { class: 'postmark__inner' },
      birthdayToday
        ? el('span', { class: 'postmark__value', text: 'Hôm nay' })
        : [
            el('span', { class: 'postmark__value', text: formatNumber(event.elapsed.value) }),
            el('span', { class: 'postmark__unit', text: UNIT[event.elapsed.unit] }),
          ],
    ),
  );
  const next = today
    ? el('span', { class: 'badge' }, icon('i-gift', { size: 'sm' }), nextMilestoneText(event))
    : el('p', { class: 'event-card__next', text: nextMilestoneText(event) });
  return el(
    'div',
    { class: 'milestone' },
    postmark,
    el(
      'div',
      { class: 'event-card__body' },
      el(heading, { class: 'event-card__name', id, text: event.name }),
      el('time', { class: 'event-card__origin', datetime: event.originDate, text: formatLocalDate(event.originDate) }),
      next,
    ),
  );
}
