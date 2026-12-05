// Page frame: skip link, header (logo, bell, account), navigation. Desktop shows the navigation as
// tabs under the header; on phones components.css turns the same <nav> into a fixed bottom bar.
//
// Every page: <main id="main" class="sheet">…</main> then
//   import { mountShell } from '/js/shell.js';
//   const shell = mountShell({ variant: 'app', active: 'diary', user: { displayName: 'Linh' } });
//   shell.setUnread(3);
// Login / sign-up pages use variant 'auth' (logo only, no navigation).
// nav: false keeps the header (logo, bell, account) but hides the feature navigation; used until
// the user is paired, since the feature pages need a couple (SPEC §8). A page that learns only later
// whether the user is paired (account page) calls shell.showNav(). bell: false hides the bell
// until the notifications page exists (slice 9).
// Polling the unread count every notification.poll-interval comes with slice 9 (BR-NT-5).

import { el, icon } from './dom.js';

export const NAV_ITEMS = [
  { key: 'home', label: 'Trang chủ', href: '/', icon: 'i-home' },
  { key: 'diary', label: 'Nhật ký', href: '/diary/diary.html', icon: 'i-diary' },
  { key: 'events', label: 'Sự kiện', href: '/event/events.html', icon: 'i-calendar' },
  // Slice 7 opened the "Bí mật" page with star gifting; slice 8 adds the Secrets to it.
  // The navigation only lists pages that exist (SPEC §10, slice 5).
  { key: 'secret', label: 'Bí mật', href: '/secret/secret.html', icon: 'i-envelope' },
  { key: 'saved', label: 'Đã lưu', href: '/saved/saved.html', icon: 'i-bookmark' },
];

const SVG_NS = 'http://www.w3.org/2000/svg';

/**
 * @param {object} options
 * @param {'app'|'auth'} [options.variant]
 * @param {string} [options.active] key from NAV_ITEMS for the current page
 * @param {{displayName: string}} [options.user]
 * @param {boolean} [options.nav] false hides the feature navigation (variant 'app' only)
 * @param {boolean} [options.bell] false hides the notification bell (variant 'app' only)
 * @returns {{setUnread: (n: number) => void, setUser: (user: {displayName: string}) => void,
 *   showNav: () => void}}
 */
export function mountShell({ variant = 'app', active, user, nav = true, bell: showBell = true } = {}) {
  const main = document.querySelector('main') ?? document.body.firstElementChild;
  if (main && !main.id) main.id = 'main';

  const header = el('header', { class: 'app-header' }, brand());
  let bell = null;
  let account = null;

  if (variant === 'app') {
    bell = showBell
      ? el(
          'a',
          { class: 'btn btn--icon bell', href: '/notification/notifications.html', 'aria-label': 'Thông báo' },
          icon('i-bell', { size: 'lg' }),
        )
      : null;
    account = el('a', { class: 'avatar', href: '/auth/account.html', 'aria-label': 'Tài khoản' });
    header.append(el('div', { class: 'header-actions' }, bell, account));
    if (nav) header.append(navigation(active));
  }

  const skip = el('a', { class: 'skip-link', href: `#${main?.id ?? 'main'}` }, 'Bỏ qua tới nội dung');
  document.body.prepend(skip, header);

  const shell = {
    setUnread(count) {
      if (!bell) return;
      bell.querySelector('.bell__count')?.remove();
      if (count > 0) {
        bell.append(el('span', { class: 'bell__count', 'aria-hidden': 'true' }, count > 99 ? '99+' : String(count)));
        bell.setAttribute('aria-label', `Thông báo, ${count} chưa đọc`);
      } else {
        bell.setAttribute('aria-label', 'Thông báo');
      }
    },
    /** Show the feature navigation (once): the user turned out to be paired. */
    showNav() {
      if (variant !== 'app' || header.querySelector('.nav')) return;
      header.append(navigation(active));
    },
    setUser(next) {
      if (!account || !next?.displayName) return;
      account.textContent = initial(next.displayName);
      account.setAttribute('aria-label', `Tài khoản của ${next.displayName}`);
    },
  };
  if (user) shell.setUser(user);
  return shell;
}

function brand() {
  const logo = document.createElementNS(SVG_NS, 'svg');
  logo.setAttribute('class', 'brand__logo');
  logo.setAttribute('aria-hidden', 'true');
  const use = document.createElementNS(SVG_NS, 'use');
  use.setAttribute('href', '/img/icons.svg#logo');
  logo.append(use);
  return el('a', { class: 'brand', href: '/' }, logo, el('span', { class: 'brand__name' }, 'LoveSecret'));
}

function navigation(active) {
  return el(
    'nav',
    { class: 'nav', 'aria-label': 'Chức năng' },
    NAV_ITEMS.map((item) =>
      el(
        'a',
        { class: 'nav__link', href: item.href, 'aria-current': item.key === active ? 'page' : null },
        icon(item.icon),
        el('span', {}, item.label),
      ),
    ),
  );
}

/** First letter of a display name, e.g. "Linh" → "L", "Ánh" → "Á" (NFC keeps accents together). */
function initial(name) {
  const first = [...String(name).trim().normalize('NFC')][0] ?? '?';
  return first.toLocaleUpperCase('vi-VN');
}
