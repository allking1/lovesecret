// One Kỷ niệm (Archive, SPEC BR-BR-9) as a bundle of letters tied with a ribbon, shared by the
// Kỷ niệm page (breakup/archives.html) and the home page of someone not paired.
//
//   list.append(el('li', {}, keepsake(archive)));
//
// The bundle is a link to the archive's own page. The names are written on the top letter; the
// partner's name is their current display name (DATA-MODEL §3.13) and only enters as text.

import { el, icon } from './dom.js';
import { formatLocalDate } from './format.js';

export const ARCHIVES_PAGE = '/breakup/archives.html';

/** The page that reads one archive. */
export function archiveUrl(id) {
  return `/breakup/archive.html?id=${encodeURIComponent(String(id))}`;
}

/** "12/03/2026 – 18/12/2026". */
export function archiveSpan(archive) {
  return `${formatLocalDate(archive.startedOn)} – ${formatLocalDate(archive.endedOn)}`;
}

/**
 * @param {{id: number, partner: {displayName: string}, startedOn: string, endedOn: string}} archive
 *   ArchiveSummaryResponse
 * @returns {HTMLAnchorElement} a.keepsake
 */
export function keepsake(archive) {
  const names = `Bạn và ${archive.partner.displayName}`;
  return el(
    'a',
    { class: 'keepsake', href: archiveUrl(archive.id) },
    el(
      'span',
      { class: 'keepsake__bundle', 'aria-hidden': 'true' },
      el('span', { class: 'keepsake__sheet keepsake__sheet--back' }),
      el('span', { class: 'keepsake__sheet' }),
      el('span', { class: 'keepsake__ribbon keepsake__ribbon--down' }),
      el('span', { class: 'keepsake__ribbon keepsake__ribbon--across' }),
      icon('seal', { className: 'keepsake__seal' }),
      el('span', { class: 'keepsake__names', text: names }),
    ),
    // The picture is hidden from screen readers: the link reads "Bạn và Lan, 12/03/2026 – 18/12/2026".
    el('span', { class: 'visually-hidden', text: `${names}, ` }),
    el('span', { class: 'keepsake__dates', text: archiveSpan(archive) }),
  );
}
