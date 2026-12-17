// Display formatting in Vietnamese, always in the business time zone (SPEC §1: Asia/Ho_Chi_Minh).
// These functions only format; the server decides every time-based state (SPEC §7.3).

export const TIME_ZONE = 'Asia/Ho_Chi_Minh';
// Part of the code format (BR-PC-1), not configuration; same as PairCodeFormat on the server.
export const PAIR_CODE_LENGTH = 8;
/** Upper-case letters and digits without the look-alikes 0 O 1 I L (BR-PC-1). */
export const PAIR_CODE_ALPHABET = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';

const dateFormat = new Intl.DateTimeFormat('vi-VN', {
  timeZone: TIME_ZONE, day: '2-digit', month: '2-digit', year: 'numeric',
});
const timeFormat = new Intl.DateTimeFormat('vi-VN', {
  timeZone: TIME_ZONE, hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});
// en-CA gives YYYY-MM-DD, handy for comparing calendar days.
const dayKeyFormat = new Intl.DateTimeFormat('en-CA', {
  timeZone: TIME_ZONE, year: 'numeric', month: '2-digit', day: '2-digit',
});

const toDate = (value) => (value instanceof Date ? value : new Date(value));
const dayKey = (value) => dayKeyFormat.format(toDate(value));

/** "k7m2 qx9p" → "K7M2QX9P": what the user typed, without spaces/dashes, upper case (BR-PC-1). */
export function normalizePairCode(input) {
  return String(input ?? '').replace(/[\s-]/g, '').toUpperCase();
}

/** "K7M2QX9P" → "K7M2-QX9P". */
export function formatPairCode(code) {
  const c = normalizePairCode(code);
  return c.length === PAIR_CODE_LENGTH ? `${c.slice(0, 4)}-${c.slice(4)}` : c;
}

/** Instant → "21/11/2026". */
export function formatDate(value) {
  return dateFormat.format(toDate(value));
}

/** Instant → "06/12" (with the year, "06/12/2025", when it is not this year): when a Secret was opened. */
export function formatDayMonth(value, now = new Date()) {
  const full = formatDate(value);
  return dayKey(value).slice(0, 4) === dayKey(now).slice(0, 4) ? full.slice(0, 5) : full;
}

/** Instant → "20:41". */
export function formatTime(value) {
  return timeFormat.format(toDate(value));
}

/** Instant → "21/11/2026, 20:41". */
export function formatDateTime(value) {
  return `${formatDate(value)}, ${formatTime(value)}`;
}

/** LocalDate string from the API ("2026-11-21") → "21/11/2026", without any time-zone shift. */
export function formatLocalDate(isoDate) {
  const [y, m, d] = String(isoDate).split('-');
  return `${d}/${m}/${y}`;
}

/** Handwritten day on a diary page: "21 tháng 11" (year added when not this year). */
export function formatLetterDay(value, now = new Date()) {
  const [y, m, d] = dayKey(value).split('-').map(Number);
  const year = y === Number(dayKey(now).slice(0, 4)) ? '' : ` năm ${y}`;
  return `${d} tháng ${m}${year}`;
}

/** Handwritten date on a diary page: "21 tháng 11, 20:41" (year added when not this year). */
export function formatLetterDate(value, now = new Date()) {
  return `${formatLetterDay(value, now)}, ${formatTime(value)}`;
}

/** Notification time: "vừa xong", "5 phút trước", "3 giờ trước", "Hôm qua, 21:30", "19/11/2026, 08:00". */
export function formatRelative(value, now = new Date()) {
  const date = toDate(value);
  const minutes = Math.floor((now - date) / 60000);
  if (minutes < 1) return 'vừa xong';
  if (minutes < 60) return `${minutes} phút trước`;
  if (dayKey(date) === dayKey(now)) return `${Math.floor(minutes / 60)} giờ trước`;
  const yesterday = new Date(now.getTime() - 24 * 3600 * 1000);
  if (dayKey(date) === dayKey(yesterday)) return `Hôm qua, ${formatTime(date)}`;
  return formatDateTime(date);
}

/** Whether `value` falls on the same day as `now` in Asia/Ho_Chi_Minh (the "Hôm nay" group). */
export function isSameDay(value, now = new Date()) {
  return dayKey(value) === dayKey(now);
}

/** When a Status was written, shown on hover: "viết lúc 08:12", or "viết lúc 20:41 hôm qua". */
export function formatWrittenAt(value, now = new Date()) {
  const time = formatTime(value);
  if (dayKey(value) === dayKey(now)) return `viết lúc ${time}`;
  const yesterday = new Date(toDate(now).getTime() - 24 * 3600 * 1000);
  return dayKey(value) === dayKey(yesterday) ? `viết lúc ${time} hôm qua` : `viết lúc ${formatDateTime(value)}`;
}

/**
 * Time left, for "còn …" labels. Under 1 hour "3:42", under 1 day "14 giờ", else "2 ngày 5 giờ".
 * Returns null when nothing is left.
 */
export function formatRemaining(milliseconds) {
  if (milliseconds <= 0) return null;
  const totalSeconds = Math.ceil(milliseconds / 1000);
  if (totalSeconds < 3600) {
    const m = Math.floor(totalSeconds / 60);
    const s = String(totalSeconds % 60).padStart(2, '0');
    return `${m}:${s}`;
  }
  const totalHours = Math.floor(totalSeconds / 3600);
  if (totalHours < 24) return `${totalHours} giờ`;
  const days = Math.floor(totalHours / 24);
  const hours = totalHours % 24;
  return hours ? `${days} ngày ${hours} giờ` : `${days} ngày`;
}

/** 1234 → "1.234". */
export function formatNumber(n) {
  return Number(n).toLocaleString('vi-VN');
}
