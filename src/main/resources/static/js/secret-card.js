// A Secret (SPEC §5.6) as a .secret card: an envelope seen from the back (BR-SC-15), shared by the
// "Bí mật" page and the home summary.
//   SEALED   flap closed by the blossom wax seal, the price on a star stamp in the corner;
//   PRIVATE  flap open, the letter sticking out (only the author ever sees it);
//   OPENED   flap open, the wax seal cracked in two.
//
//   const node = secretCard(secret, { partnerName, balance, paused, onOpen, onRead, … });
//
// The card only draws what the caller's view allows and calls back; the page talks to the server.
// Buttons are kept to what each state needs (one secondary action, the rest quiet: the page's one
// primary button is "Tặng N sao"). User text (the
// title) only enters through el().

import { el, icon } from './dom.js';
import { formatDayMonth } from './format.js';

const SVG_NS = 'http://www.w3.org/2000/svg';

/**
 * The envelope alone (the card's picture, also used small on the home page).
 * @param {object} secret an Own, Sealed or Opened SecretResponse
 * @param {{dim?: boolean, label?: string, onClick?: () => void}} [options] with onClick it is a button
 */
export function secretEnvelope(secret, { dim = false, label, onClick } = {}) {
  const sealed = secret.status === 'SEALED';
  const children = [
    el('img', {
      class: 'secret__art',
      src: sealed ? '/img/secret-envelope.svg' : '/img/secret-envelope-open.svg',
      width: '400',
      height: sealed ? '250' : '310',
      alt: '',
    }),
    sealed ? seal() : null,
    sealed && secret.price != null ? stamp(secret.price) : null, // a Kỷ niệm keeps no price
    secret.status === 'OPENED'
      ? el('img', { class: 'secret__broken', src: '/img/seal-broken.svg', width: '76', height: '70', alt: '' })
      : null,
    secret.title
      ? el('span', { class: 'secret__title', text: secret.title })
      : el('span', { class: 'secret__title secret__title--empty', text: 'Không có tiêu đề' }),
    sealed && secret.price != null ? el('span', { class: 'visually-hidden', text: `, giá ${secret.price} sao` }) : null,
  ];
  if (!onClick) return el('div', { class: 'secret__envelope' }, children);
  return el('button', { type: 'button', class: 'secret__envelope', 'aria-label': label, onClick }, children);
}

/**
 * @param {object} secret
 * @param {{
 *   partnerName: string,
 *   balance?: number|null,      // the reader's stars, to say how many are missing (null: unknown)
 *   paused?: boolean,           // couple PAUSED: nothing changes, opened Secrets still read and save
 *   now?: Date,
 *   onOpen?: (secret, button) => void,         // partner's SEALED: "Mở bằng N sao"
 *   onRead?: (secret) => void,                 // OPENED (both sides), own while PAUSED
 *   onToggleSave?: (secret, button) => void,   // partner's OPENED
 *   onEdit?: (secret) => void,                 // own PRIVATE / SEALED
 *   onSeal?: (secret, button) => void,
 *   onChangePrice?: (secret, button) => void,
 *   onWithdraw?: (secret, button) => void,
 *   onDelete?: (secret, button) => void,
 * }} options
 * @returns {HTMLElement}
 */
export function secretCard(secret, options) {
  return secret.mine ? ownCard(secret, options) : partnerCard(secret, options);
}

function partnerCard(secret, { balance = null, paused = false, now = new Date(), onOpen, onRead, onToggleSave }) {
  if (secret.status === 'OPENED') {
    const saved = secret.savedItemId != null;
    return card(
      secret,
      'secret--opened',
      secretEnvelope(secret, { label: readLabel(secret), onClick: () => onRead(secret) }),
      note(`Mở ngày ${formatDayMonth(secret.openedAt, now)}`),
      [
        button(saved ? 'Đã lưu' : 'Lưu', 'btn--secondary', saved ? 'i-bookmark-filled' : 'i-bookmark', (target) => onToggleSave(secret, target), {
          'aria-pressed': String(saved),
          dataset: { role: 'save' },
        }),
      ],
    );
  }
  const missing = balance == null ? 0 : secret.price - balance;
  let action;
  if (paused) action = el('button', { type: 'button', class: 'btn', disabled: true }, 'Đang tạm ngưng');
  else if (missing > 0) action = el('button', { type: 'button', class: 'btn', disabled: true }, `Cần thêm ${missing} sao`);
  else action = button(`Mở bằng ${secret.price} sao`, 'btn--secondary', 'star', (target) => onOpen(secret, target), { dataset: { role: 'open' } });
  return card(secret, missing > 0 || paused ? 'secret--sealed secret--dim' : 'secret--sealed', secretEnvelope(secret, { dim: missing > 0 }), null, [action]);
}

function ownCard(secret, { partnerName, paused = false, now = new Date(), onRead, onEdit, onSeal, onChangePrice, onWithdraw, onDelete }) {
  const del = () => button('Xóa', 'btn--quiet', null, (target) => onDelete(secret, target), { dataset: { role: 'delete' } });
  if (secret.status === 'OPENED') {
    return card(
      secret,
      'secret--opened',
      secretEnvelope(secret, { label: readLabel(secret), onClick: () => onRead(secret) }),
      note(`${partnerName} đã mở ngày ${formatDayMonth(secret.openedAt, now)}`),
      paused ? [] : [del()],
    );
  }
  // While PAUSED nothing changes: the envelope only opens the letter to read it again.
  const envelope = paused
    ? secretEnvelope(secret, { label: readLabel(secret), onClick: () => onRead(secret) })
    : secretEnvelope(secret, { label: `Sửa ${name(secret)}`, onClick: () => onEdit(secret) });
  if (secret.status === 'PRIVATE') {
    return card(
      secret,
      'secret--open',
      envelope,
      note(icon('i-eye-off', { size: 'sm' }), 'Chỉ mình bạn thấy'),
      paused ? [] : [button('Niêm phong', 'btn--secondary', null, (target) => onSeal(secret, target), { dataset: { role: 'seal' } }), del()],
    );
  }
  return card(
    secret,
    'secret--sealed',
    envelope,
    null,
    paused
      ? []
      : [
          button('Đổi giá', 'btn--secondary', null, (target) => onChangePrice(secret, target), { dataset: { role: 'price' } }),
          button('Rút lại', 'btn--quiet', null, (target) => onWithdraw(secret, target), { dataset: { role: 'withdraw' } }),
          del(),
        ],
  );
}

/**
 * A Secret kept in a Kỷ niệm (BR-BR-9): the envelope as it was when the couple ended (no price: the
 * archive keeps none), a line under it that always shows, and a click that reads it.
 * @param {object} item ArchiveItemResponse of type SECRET {origin, mine, title, content, state, …}
 * @param {{partnerName: string, onRead: (item) => void}} options
 */
export function archivedSecretCard(item, { partnerName, onRead }) {
  const status = item.mine ? item.state : 'OPENED'; // a saved copy was an opened Secret
  const modifier = { PRIVATE: 'secret--open', SEALED: 'secret--sealed', OPENED: 'secret--opened' }[status];
  return card(
    item,
    modifier,
    secretEnvelope({ ...item, status }, { label: readLabel(item), onClick: () => onRead(item) }),
    null,
    [el('span', { class: 'badge badge--muted' }, archivedNote(item, partnerName))],
  );
}

/** The badge's parts: "Chưa niêm phong", "Lan chưa mở", "Lan đã mở", or a bookmark and "Đã lưu". */
export function archivedNote(item, partnerName) {
  if (!item.mine) return [icon('i-bookmark-filled', { size: 'sm' }), 'Đã lưu'];
  if (item.state === 'PRIVATE') return ['Chưa niêm phong'];
  return [item.state === 'SEALED' ? `${partnerName} chưa mở` : `${partnerName} đã mở`];
}

/** A short line floating over the envelope's top edge, shown on hover or focus (CSS). */
function note(...content) {
  return el('p', { class: 'secret__note' }, el('span', { class: 'badge' }, content));
}

function card(secret, modifier, envelope, noteLine, actions) {
  return el(
    'article',
    { class: `secret ${modifier}`, dataset: { id: String(secret.id) } },
    noteLine,
    envelope,
    actions.length ? el('div', { class: 'secret__actions' }, actions) : null,
  );
}

function button(label, variant, iconName, run, extra = {}) {
  const target = el(
    'button',
    { type: 'button', class: `btn ${variant}`, ...extra, onClick: () => run(target) },
    iconName ? icon(iconName) : null,
    label,
  );
  return target;
}

function name(secret) {
  return secret.title ? `Bí mật “${secret.title}”` : 'Bí mật không có tiêu đề';
}

function readLabel(secret) {
  return `Đọc ${name(secret)}`;
}

function seal() {
  return sprite('seal', 'secret__seal');
}

function stamp(price) {
  return el(
    'span',
    { class: 'stamp stamp--xs secret__stamp', 'aria-hidden': 'true' },
    el('span', { class: 'stamp__inner' }, sprite('sprig', 'stamp__sprig'), el('span', { class: 'stamp__value', text: String(price) }), sprite('star', 'stamp__icon')),
  );
}

function sprite(symbol, className) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('class', className);
  svg.setAttribute('aria-hidden', 'true');
  const use = document.createElementNS(SVG_NS, 'use');
  use.setAttribute('href', `/img/icons.svg#${symbol}`);
  svg.append(use);
  return svg;
}
