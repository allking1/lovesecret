// The Secrets part of the "Bí mật" page (secret/secret.html), SPEC §5.6, BR-SC-15. secret.js mounts it
// and tells it about the wallet and PAUSED; this module talks to /api/secrets and /api/saved-items.
// - Two tabs: "Của {tên}" (the partner's SEALED and OPENED ones, default) and "Của bạn" (own, every state,
//   with the "Viết Bí mật mới" envelope first). Page by page with "Xem thêm".
// - Partner's SEALED: "Mở bằng N sao" asks first (stars are not given back), then opens with the price
//   the reader saw (BR-SC-8): the seal cracks and the letter opens in the reader. A new price, a Secret
//   taken back or deleted, too few stars: the card shows the new state and a toast says what happened.
// - Own: the envelope opens the writer (PRIVATE, SEALED) or the reader (OPENED). Niêm phong / Đổi giá in a
//   small price modal, Rút lại without asking (the text stays), Xóa always asks.
// - Long Secrets turn pages in the reader and the writer, as diary pages do (js/diary-reader.js,
//   js/diary-writer.js).
// - PAUSED (BR-BR-2): nothing changes; opened Secrets are still read and saved.
// - The first page reloads every minute (prices change, the partner seals or takes back).

import { ApiError, api } from '/js/api.js';
import { $, $$, el, icon } from '/js/dom.js';
import { confirmDialog } from '/js/dialog.js';
import { openDiaryReader } from '/js/diary-reader.js';
import { openDiaryWriter } from '/js/diary-writer.js';
import { showFieldErrors, withBusy } from '/js/form.js';
import { formatDayMonth } from '/js/format.js';
import { DEFAULT_PRICE, openPriceModal, pricePicker } from '/js/price-picker.js';
import { secretCard } from '/js/secret-card.js';
import { toast } from '/js/toast.js';

const SECRETS = '/api/secrets';
const SAVED = '/api/saved-items';
/** limits.secret-title / limits.secret-content on the server: only drive the counter. */
const TITLE_MAX = 100;
const CONTENT_MAX = 10_000;
/** The seal cracks for --duration-slow before the letter opens; go on anyway if no animationend comes. */
const CRACK_FALLBACK_MS = 800;
const UNEXPECTED_ERROR = 'Đã có lỗi xảy ra, vui lòng thử lại sau.';

/**
 * @param {{
 *   names: {me: string, partner: string},
 *   paused: boolean,
 *   wallet: () => object|null,                 // the reader's wallet as last loaded
 *   onSpent: () => Promise<void>,              // reload the wallet after stars were spent
 *   onPaused: () => void,                      // the server said COUPLE_PAUSED
 *   onError: (error) => boolean,               // signed out / unpaired: handled, stop
 * }} options
 */
export function mountSecrets({ names, paused: startPaused, wallet, onSpent, onPaused, onError }) {
  const region = $('#secret-region');
  const panel = $('#secret-panel');
  const more = $('#secret-more');
  const moreButton = $('#secret-more-button');
  const skeleton = region.firstElementChild;
  const tabs = $$('[role="tab"]', $('#secret-tabs'));

  let author = 'partner';
  let paused = startPaused;
  /** Secrets on screen for the current tab: id → {secret, item: <li>}, in list order. */
  let shown = new Map();
  let list = null;
  let composer = null;
  let cursor = null;
  let pagedOn = false; // "Xem thêm" was used: a refresh then never removes cards
  let loaded = false;
  // A background reload must not overwrite what a change just did (see diary.js).
  let version = 0;
  let pending = 0;
  let refreshing = false;
  /** Text left in the writer when it closed: a new Secret under 'new', an edit under its id. */
  const drafts = new Map();

  $('#tab-partner').textContent = `Của ${names.partner}`;
  for (const tab of tabs) {
    tab.addEventListener('click', () => selectTab(tab));
    tab.addEventListener('keydown', moveBetweenTabs);
  }
  moreButton.addEventListener('click', showMore);
  loadFirst();

  return {
    refresh,
    setPaused(next) {
      if (next === paused) return;
      paused = next;
      rerenderAll();
    },
    /** The balance decides "Mở bằng N sao" or "Cần thêm M sao". */
    walletChanged() {
      if (author === 'partner') rerenderAll();
    },
  };

  // ---------- Tabs and pages ----------

  function selectTab(tab) {
    if (tab.dataset.author === author) return;
    for (const other of tabs) {
      const selected = other === tab;
      other.setAttribute('aria-selected', String(selected));
      other.tabIndex = selected ? 0 : -1;
    }
    panel.setAttribute('aria-labelledby', tab.id);
    author = tab.dataset.author;
    loadFirst();
  }

  function moveBetweenTabs(event) {
    const index = tabs.indexOf(event.currentTarget);
    const step = { ArrowRight: 1, ArrowLeft: -1, Home: -index, End: tabs.length - 1 - index }[event.key];
    if (step === undefined) return;
    event.preventDefault();
    const next = tabs[(index + step + tabs.length) % tabs.length];
    next.focus();
    selectTab(next);
  }

  async function loadFirst() {
    const asked = author;
    version++;
    shown = new Map();
    list = el('ul', { class: 'secret-grid', 'aria-labelledby': `tab-${asked === 'me' ? 'mine' : 'partner'}` });
    composer = asked === 'me' ? composerItem() : null;
    if (composer) list.append(composer);
    cursor = null;
    pagedOn = false;
    more.hidden = true;
    region.setAttribute('aria-busy', 'true');
    region.replaceChildren(skeleton);
    try {
      const page = await api('GET', `${SECRETS}?author=${asked}`);
      if (asked !== author) return;
      page.items.forEach((secret) => place(secret));
      setCursor(page);
      loaded = true;
      showList();
    } catch (error) {
      if (asked !== author || onError(error)) return;
      showListError(error);
    } finally {
      if (asked === author) region.removeAttribute('aria-busy');
    }
  }

  async function showMore() {
    const asked = author;
    try {
      const page = await withBusy(moreButton, 'Đang tải', () =>
        api('GET', `${SECRETS}?author=${asked}&cursor=${encodeURIComponent(cursor)}`),
      );
      if (asked !== author) return;
      pagedOn = true;
      page.items.forEach((secret) => place(secret));
      setCursor(page);
    } catch (error) {
      if (onError(error)) return;
      toast(messageOf(error), { type: 'error' });
    }
  }

  function setCursor(page) {
    cursor = page.hasMore ? page.nextCursor : null;
    more.hidden = !cursor;
  }

  /** Add a Secret once: at the end (paging), or first (just written, or new since the last reload). */
  function place(secret, { top = false } = {}) {
    if (shown.has(secret.id)) return update(secret);
    const item = el('li', {}, card(secret));
    shown.set(secret.id, { secret, item });
    if (top) (composer ? composer.after(item) : list.prepend(item));
    else list.append(item);
    showList();
  }

  /** Draw a Secret again when it changed. */
  function update(secret) {
    const entry = shown.get(secret.id);
    if (!entry) return;
    if (JSON.stringify(entry.secret) === JSON.stringify(secret)) return;
    entry.secret = secret;
    redraw(entry);
  }

  function redraw(entry) {
    const focusedRole = entry.item.contains(document.activeElement) ? document.activeElement.dataset?.role : null;
    entry.item.replaceChildren(card(entry.secret));
    if (focusedRole) $(`[data-role="${focusedRole}"]`, entry.item)?.focus();
  }

  function rerenderAll() {
    if (composer) {
      const next = composerItem();
      composer.replaceWith(next);
      composer = next;
    }
    for (const entry of shown.values()) redraw(entry);
  }

  /** Take a card away: slides out when the user did it, at once otherwise. */
  function remove(id, { animate = true } = {}) {
    const entry = shown.get(id);
    if (!entry) return;
    shown.delete(id);
    const node = entry.item.firstElementChild;
    const done = () => {
      entry.item.remove();
      showList();
    };
    if (!animate || !node || matchMedia('(prefers-reduced-motion: reduce)').matches) return done();
    node.classList.add('secret--leaving');
    node.addEventListener('animationend', done, { once: true });
    setTimeout(done, 400); // hidden tab: no animationend
  }

  function card(secret) {
    return secretCard(secret, {
      partnerName: names.partner,
      balance: wallet()?.balance ?? null,
      paused,
      onOpen: open,
      onRead: read,
      onToggleSave: toggleSave,
      onEdit: edit,
      onSeal: seal,
      onChangePrice: changePrice,
      onWithdraw: withdraw,
      onDelete: remove_,
    });
  }

  /** The list; the partner's tab with nothing yet says so (the own tab always has the composer). */
  function showList() {
    if (shown.size > 0 || composer) {
      if (region.firstChild !== list) region.replaceChildren(list);
      return;
    }
    region.replaceChildren(
      el(
        'div',
        { class: 'empty' },
        el('img', { class: 'empty__art', src: '/img/empty-envelope.svg', width: '150', height: '120', alt: '' }),
        el('p', { class: 'empty__title', text: `${names.partner} chưa gửi Bí mật nào.` }),
      ),
    );
  }

  function showListError(error) {
    region.replaceChildren(
      el(
        'div',
        { class: 'error-state', role: 'alert' },
        icon('i-alert', { className: 'error-state__icon' }),
        el('p', { text: messageOf(error) }),
        el('button', { type: 'button', class: 'btn btn--secondary', onClick: loadFirst }, icon('i-refresh'), 'Thử lại'),
      ),
    );
  }

  /** "Viết Bí mật mới": opens the writer; locked while PAUSED. */
  function composerItem() {
    return el(
      'li',
      { class: 'stack stack--sm secret-grid__composer' },
      el(
        'button',
        { type: 'button', class: 'secret-composer', 'aria-haspopup': 'dialog', disabled: paused, onClick: write },
        icon('i-quill'),
        'Viết Bí mật mới',
      ),
      paused
        ? el('p', { class: 'locked-note' }, icon('i-lock', { size: 'sm' }), 'Đang tạm ngưng nên chưa viết được.')
        : null,
    );
  }

  // ---------- The partner's Secrets ----------

  async function open(secret, button) {
    const balance = wallet()?.balance;
    const ok = await confirmDialog({
      title: 'Mở Bí mật này?',
      message:
        balance == null
          ? 'Sao đã dùng không lấy lại được.'
          : `Ví còn ${balance - secret.price} sao sau khi mở. Sao đã dùng không lấy lại được.`,
      confirmLabel: `Mở bằng ${secret.price} sao`,
      cancelLabel: 'Để sau',
      confirmIcon: 'star',
    });
    if (!ok || !button.isConnected) return;
    try {
      const opened = await act(() => withBusy(button, 'Đang mở', () => api('POST', `${SECRETS}/${secret.id}/open`, { price: secret.price })));
      await crack(secret.id);
      update(opened);
      onSpent();
      read(opened);
    } catch (error) {
      await refused(error, secret);
    }
  }

  /** The seal on the card breaks before the letter comes out. */
  function crack(id) {
    const node = shown.get(id)?.item.firstElementChild;
    if (!node || matchMedia('(prefers-reduced-motion: reduce)').matches) return Promise.resolve();
    return new Promise((resolve) => {
      node.classList.add('secret--cracking');
      const timer = setTimeout(resolve, CRACK_FALLBACK_MS);
      node.addEventListener(
        'animationend',
        () => {
          clearTimeout(timer);
          resolve();
        },
        { once: true },
      );
    });
  }

  function read(secret) {
    const opened = secret.status === 'OPENED';
    const note = !opened
      ? null
      : secret.mine
        ? `${names.partner} đã mở ngày ${formatDayMonth(secret.openedAt)}`
        : `Mở ngày ${formatDayMonth(secret.openedAt)}`;
    const saveButton = () => {
      const current = shown.get(secret.id)?.secret ?? secret;
      const isSaved = current.savedItemId != null;
      const target = el(
        'button',
        {
          type: 'button',
          class: 'btn btn--secondary entry__save',
          'aria-pressed': String(isSaved),
          onClick: async () => {
            if (await toggleSave(current, target)) {
              const next = saveButton();
              target.replaceWith(next);
              next.focus();
            }
          },
        },
        icon(isSaved ? 'i-bookmark-filled' : 'i-bookmark'),
        isSaved ? 'Đã lưu' : 'Lưu',
      );
      return target;
    };
    return openDiaryReader(
      { ...secret, writtenAt: secret.writtenAt ?? secret.createdAt },
      {
        secret: true,
        signature: secret.mine ? 'Bạn' : names.partner,
        note,
        action: !secret.mine && opened ? saveButton : null,
      },
    );
  }

  /** Lưu / Đã lưu (BR-SC-11): the card and the reader say the same. Resolves true when it changed. */
  async function toggleSave(secret, button) {
    const save = secret.savedItemId == null;
    try {
      const savedItemId = await act(() =>
        withBusy(button, save ? 'Đang lưu' : 'Đang bỏ lưu', async () => {
          if (save) return (await api('POST', SAVED, { sourceType: 'SECRET', sourceId: secret.id })).id;
          await api('DELETE', `${SAVED}/${secret.savedItemId}`);
          return null;
        }),
      );
      const next = { ...(shown.get(secret.id)?.secret ?? secret) };
      if (savedItemId == null) delete next.savedItemId;
      else next.savedItemId = savedItemId;
      update(next);
      toast(save ? `Đã lưu Bí mật của ${names.partner}.` : 'Đã bỏ lưu.');
      return true;
    } catch (error) {
      await refused(error, secret);
      return false;
    }
  }

  // ---------- Own Secrets ----------

  /** "Viết Bí mật mới" (BR-SC-1, BR-SC-2): kept PRIVATE ("Cất riêng") or sealed straight away. */
  function write() {
    const draft = drafts.get('new') ?? { title: '', text: '' };
    let price = DEFAULT_PRICE;
    let done = false;
    let writer = null;
    const picker = pricePicker({ value: price, onChange: (next) => {
      price = next;
      writer?.setActions(actions());
    } });
    const actions = () => [
      { label: 'Cất riêng', variant: 'secondary', run: (text, button, fields) => create(text, fields, button, null) },
      { label: `Niêm phong với ${price} sao`, variant: 'primary', submit: true, run: (text, button, fields) => create(text, fields, button, price) },
    ];
    writer = openDiaryWriter({
      title: 'Viết Bí mật',
      hideTitle: true,
      label: 'Nội dung Bí mật',
      text: draft.text,
      placeholder: 'Điều bạn muốn giữ kín…',
      signature: 'Bạn',
      maxLength: CONTENT_MAX,
      titleField: { value: draft.title, placeholder: 'Tiêu đề', label: 'Tiêu đề', max: TITLE_MAX },
      extra: picker.node,
      actions: actions(),
      onClose: (text, fields) => {
        if (done || (!text && !fields.title)) drafts.delete('new');
        else drafts.set('new', { title: fields.title, text });
      },
    });

    async function create(text, fields, button, sealPrice) {
      let written;
      try {
        written = await act(() =>
          withBusy(button, sealPrice ? 'Đang niêm phong' : 'Đang cất', () => api('POST', SECRETS, { title: fields.title, content: text })),
        );
      } catch (error) {
        return writerRefused(writer, error);
      }
      done = true;
      if (sealPrice) {
        try {
          written = await act(() => api('PUT', `${SECRETS}/${written.id}/price`, { price: sealPrice }));
        } catch (error) {
          // Written but not sealed: it stays PRIVATE; say why.
          showOwn(written);
          writer.close();
          return refused(error, written);
        }
      }
      showOwn(written);
      writer.close();
      toast(sealPrice ? `Đã niêm phong, ${names.partner} sẽ thấy phong thư này.` : 'Đã cất Bí mật, chỉ mình bạn thấy.');
    }
  }

  /** A Secret just written appears first in "Của bạn" (and only there). */
  function showOwn(secret) {
    if (author === 'me') place(secret, { top: true });
  }

  /** Sửa (BR-SC-3, BR-SC-14): PRIVATE can also be sealed from here; SEALED keeps its price. */
  function edit(secret) {
    const draft = drafts.get(secret.id) ?? { title: secret.title ?? '', text: secret.content };
    const isPrivate = secret.status === 'PRIVATE';
    let price = DEFAULT_PRICE;
    let writer = null;
    let done = false;
    const picker = isPrivate
      ? pricePicker({ value: price, onChange: (next) => {
          price = next;
          writer?.setActions(actions());
        } })
      : null;
    const actions = () =>
      isPrivate
        ? [
            { label: 'Lưu thay đổi', variant: 'secondary', run: (text, button, fields) => save(text, fields, button, null) },
            { label: `Niêm phong với ${price} sao`, variant: 'primary', submit: true, run: (text, button, fields) => save(text, fields, button, price) },
          ]
        : [{ label: 'Lưu thay đổi', variant: 'primary', submit: true, run: (text, button, fields) => save(text, fields, button, null) }];
    writer = openDiaryWriter({
      title: 'Sửa Bí mật',
      hideTitle: true,
      label: 'Nội dung Bí mật',
      text: draft.text,
      placeholder: 'Điều bạn muốn giữ kín…',
      signature: 'Bạn',
      maxLength: CONTENT_MAX,
      titleField: { value: draft.title, placeholder: 'Tiêu đề', label: 'Tiêu đề', max: TITLE_MAX },
      extra: picker?.node ?? null,
      actions: actions(),
      onClose: (text, fields) => {
        const unchanged = text === secret.content && fields.title === (secret.title ?? '');
        if (done || unchanged) drafts.delete(secret.id);
        else drafts.set(secret.id, { title: fields.title, text });
      },
    });

    async function save(text, fields, button, sealPrice) {
      let next;
      try {
        next = await act(() =>
          withBusy(button, sealPrice ? 'Đang niêm phong' : 'Đang lưu', async () => {
            const edited = await api('PATCH', `${SECRETS}/${secret.id}`, { title: fields.title, content: text });
            return sealPrice ? api('PUT', `${SECRETS}/${secret.id}/price`, { price: sealPrice }) : edited;
          }),
        );
      } catch (error) {
        // Opened meanwhile (D8): the writer keeps the text so it can be copied; the card shows OPENED.
        if (error instanceof ApiError && (error.code === 'SECRET_ALREADY_OPENED' || error.status === 404)) {
          toast(error.message, { type: 'error' });
          reloadOne(secret);
          return;
        }
        return writerRefused(writer, error);
      }
      done = true;
      update(next);
      writer.close();
      toast(sealPrice ? `Đã niêm phong, ${names.partner} sẽ thấy phong thư này.` : 'Đã lưu thay đổi.');
    }
  }

  function seal(secret) {
    openPriceModal({
      title: 'Niêm phong',
      value: DEFAULT_PRICE,
      label: (price) => `Niêm phong với ${price} sao`,
      run: (price, button, form) =>
        setPrice(secret, price, button, form, 'Đang niêm phong', `Đã niêm phong với ${price} sao.`),
    });
  }

  function changePrice(secret) {
    openPriceModal({
      title: 'Đổi giá',
      value: secret.price,
      current: secret.price,
      label: (price) => `Đổi thành ${price} sao`,
      run: (price, button, form) =>
        setPrice(secret, price, button, form, 'Đang đổi giá', `Đã đổi giá thành ${price} sao, ${names.partner} sẽ được báo.`),
    });
  }

  /** PUT …/price (BR-SC-2, BR-SC-4); resolves true when the price modal may close. */
  async function setPrice(secret, price, button, form, busyLabel, done) {
    try {
      update(await act(() => withBusy(button, busyLabel, () => api('PUT', `${SECRETS}/${secret.id}/price`, { price }))));
      toast(done);
      return true;
    } catch (error) {
      if (onError(error)) return true;
      if (error instanceof ApiError && error.fields) {
        const leftover = showFieldErrors(form, error);
        if (leftover.length) toast(leftover.join(' '), { type: 'error' });
        return false;
      }
      await refused(error, secret);
      return true;
    }
  }

  /** Rút lại (BR-SC-5): no question, the text stays and can be sealed again. */
  async function withdraw(secret, button) {
    try {
      await act(() => withBusy(button, 'Đang rút lại', () => api('DELETE', `${SECRETS}/${secret.id}/price`)));
      const next = { ...secret, status: 'PRIVATE' };
      delete next.price;
      delete next.sealedAt;
      update(next);
      toast('Đã rút lại, giờ chỉ mình bạn thấy.');
    } catch (error) {
      await refused(error, secret);
    }
  }

  /** Xóa (BR-SC-12, BR-SC-13): always asks; an opened one may live on in the partner's saved copy. */
  async function remove_(secret, button) {
    const ok = await confirmDialog({
      title: 'Xóa Bí mật này?',
      message:
        secret.status === 'OPENED'
          ? `Bạn sẽ không còn thấy Bí mật này. Nếu ${names.partner} đã lưu thì ${names.partner} vẫn giữ bản của mình.`
          : 'Bí mật sẽ mất hẳn, không lấy lại được.',
      confirmLabel: 'Xóa',
      cancelLabel: 'Giữ lại',
      danger: true,
      confirmIcon: 'i-trash',
    });
    if (!ok || !button.isConnected) return;
    try {
      await act(() => withBusy(button, 'Đang xóa', () => api('DELETE', `${SECRETS}/${secret.id}`)));
      drafts.delete(secret.id);
      remove(secret.id);
      toast('Đã xóa Bí mật.');
    } catch (error) {
      await refused(error, secret);
    }
  }

  // ---------- Refusals ----------

  /**
   * A change the server refused because the Secret moved on: the card shows the new state and a toast
   * says what happened, in the server's words (only "taken back or deleted" has its own line, BR-SC-8).
   */
  async function refused(error, secret) {
    if (onError(error)) return;
    if (!(error instanceof ApiError)) return toast(UNEXPECTED_ERROR, { type: 'error' });
    if (error.code === 'COUPLE_PAUSED') {
      toast(error.message, { type: 'error' });
      onPaused();
      return;
    }
    if (error.status === 404) {
      remove(secret.id);
      toast(secret.mine ? error.message : 'Bí mật này không còn nữa.', { type: 'error' });
      return;
    }
    toast(error.message, { type: 'error' });
    if (error.code === 'NOT_ENOUGH_STARS') onSpent();
    if (['SECRET_PRICE_CHANGED', 'SECRET_ALREADY_OPENED', 'SECRET_NOT_OPENED'].includes(error.code)) reloadOne(secret);
  }

  /** A refusal inside the writer: field errors under the letter, the rest as a toast. */
  function writerRefused(writer, error) {
    if (onError(error)) return;
    if (error instanceof ApiError && error.code === 'COUPLE_PAUSED') {
      toast(error.message, { type: 'error' });
      onPaused();
      return;
    }
    const leftover = error instanceof ApiError ? writer.showErrors(error) : [UNEXPECTED_ERROR];
    if (leftover.length) toast(leftover.join(' '), { type: 'error' });
  }

  async function reloadOne(secret) {
    try {
      update(await api('GET', `${SECRETS}/${secret.id}`));
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) remove(secret.id, { animate: false });
      else if (!onError(error)) console.error(error);
    }
  }

  // ---------- Refresh ----------

  /** The first page again: new prices and states, newly sealed ones, ones taken back (first page only). */
  async function refresh() {
    if (refreshing || !loaded || pending > 0) return;
    refreshing = true;
    const startedAt = version;
    const asked = author;
    try {
      const page = await api('GET', `${SECRETS}?author=${asked}`);
      if (version !== startedAt || pending > 0 || asked !== author) return;
      const ids = new Set(page.items.map((secret) => secret.id));
      if (!pagedOn) {
        for (const id of [...shown.keys()]) if (!ids.has(id)) remove(id, { animate: false });
      }
      // In page order: known ones are redrawn when they changed, new ones go on top in that order.
      let anchor = composer;
      for (const secret of page.items) {
        place(secret);
        const { item } = shown.get(secret.id);
        if (anchor ? anchor.nextSibling !== item : list.firstChild !== item) {
          if (anchor) anchor.after(item);
          else list.prepend(item);
        }
        anchor = item;
      }
      if (!pagedOn) setCursor(page);
      showList();
    } catch (error) {
      if (!onError(error)) console.error(error);
    } finally {
      refreshing = false;
    }
  }

  async function act(task) {
    version++;
    pending++;
    try {
      return await task();
    } finally {
      pending--;
      version++;
    }
  }

  function messageOf(error) {
    return error instanceof ApiError ? error.message : UNEXPECTED_ERROR;
  }
}

