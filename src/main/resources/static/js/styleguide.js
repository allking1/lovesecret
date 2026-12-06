// /styleguide.html: mounts the shell, shows HTML samples under each example, and wires the
// interactive demos to the real shared modules (form, dialog, toast).

import { mountShell } from './shell.js';
import { el, icon, $, $$ } from './dom.js';
import { attachCounters, attachPasswordToggles, showFieldErrors, clearFieldErrors, withBusy } from './form.js';
import { confirmDialog } from './dialog.js';
import { openGiftLetter } from './star-gift.js';
import { toast } from './toast.js';
import { PAIR_CODE_ALPHABET, formatLetterDay, formatPairCode } from './format.js';
import { attachPairCodeInput } from './pair-code-input.js';
import { mountDateInput } from './date-input.js';
import { attachInviteCopy } from './invite-card.js';
import { ApiError } from './api.js';
import { mountPostscript, STATUS_MAX_LENGTH } from './postscript.js';
import { mountEntry, DIARY_MAX_LENGTH } from './diary-entry.js';
import { openDiaryWriter } from './diary-writer.js';
import { normalizeText, textLength } from './text.js';
import { secretCard } from './secret-card.js';
import { pricePicker } from './price-picker.js';

const shell = mountShell({ variant: 'app', user: { displayName: 'Linh' } });
shell.setUnread(3);

// Postscripts and diary pages are built by JS, so mount them before the HTML samples are read.
mountPostscriptExamples();
mountDiaryExamples();
mountSecretExamples();

// ---- HTML sample under every .sg-example (the example markup is static, written in this page) ----
for (const example of $$('.sg-example')) {
  const code = dedent(example.innerHTML);
  const details = el(
    'details',
    { class: 'sg-code' },
    el('summary', {}, 'HTML mẫu'),
    el('pre', {}, el('code', { text: code })),
  );
  example.after(details);
}

function dedent(html) {
  const lines = html.replace(/^\n+|\s+$/g, '').split('\n');
  const indent = Math.min(...lines.filter((l) => l.trim()).map((l) => l.match(/^ */)[0].length));
  return lines.map((l) => l.slice(indent)).join('\n');
}

// ---- Colour swatches: contrast measured live from the computed colours ----
const paper = getComputedStyle(document.documentElement).getPropertyValue('--color-paper').trim();
for (const swatch of $$('.sg-swatch[data-token]')) {
  const token = swatch.dataset.token;
  const value = getComputedStyle(document.documentElement).getPropertyValue(token).trim();
  const against = swatch.dataset.on
    ? getComputedStyle(document.documentElement).getPropertyValue(swatch.dataset.on).trim()
    : paper;
  $('.sg-swatch__chip', swatch).style.background = `var(${token})`;
  $('.sg-swatch__value', swatch).textContent = value;
  const ratioSlot = $('.sg-swatch__ratio', swatch);
  if (ratioSlot) ratioSlot.textContent = `${contrast(value, against).toFixed(2)} : 1 ${ratioSlot.dataset.label ?? ''}`;
}

function contrast(a, b) {
  const lum = (hex) => {
    const [r, g, bl] = hex.replace('#', '').match(/../g).map((h) => parseInt(h, 16) / 255)
      .map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
    return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
  };
  const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p);
  return (x + 0.05) / (y + 0.05);
}

// ---- Icon list, read from the sprite itself ----
const iconList = $('#sg-icons');
if (iconList) {
  const sprite = new DOMParser().parseFromString(await (await fetch('/img/icons.svg')).text(), 'image/svg+xml');
  for (const symbol of sprite.querySelectorAll('symbol[id^="i-"]')) {
    iconList.append(el('li', {}, icon(symbol.id, { size: 'lg' }), symbol.id));
  }
}

// ---- Forms ----
attachCounters();
attachPasswordToggles();

$('#sg-error-demo')?.addEventListener('click', () => {
  const form = $('#sg-form');
  const leftover = showFieldErrors(
    form,
    new ApiError(400, 'VALIDATION_ERROR', 'Dữ liệu chưa hợp lệ.', {
      eventName: 'Tên sự kiện không được để trống.',
    }),
  );
  leftover.forEach((m) => toast(m, { type: 'error' }));
});
$('#sg-error-clear')?.addEventListener('click', () => clearFieldErrors($('#sg-form')));

const stepperValue = $('#sg-stars');
const stepperMax = 7;
$$('[data-step]').forEach((button) =>
  button.addEventListener('click', () => {
    const next = Math.min(stepperMax, Math.max(1, Number(stepperValue.value) + Number(button.dataset.step)));
    stepperValue.value = String(next);
    $('#sg-give').lastChild.textContent = `Tặng ${next} sao`;
    $('[data-step="-1"]').disabled = next <= 1;
    $('[data-step="1"]').disabled = next >= stepperMax;
  }),
);

$('#sg-busy')?.addEventListener('click', (event) =>
  withBusy(event.currentTarget, 'Đang tặng', () => new Promise((r) => setTimeout(r, 1500)))
    .then(() => toast('Đã tặng 3 sao cho Khoa.')),
);

// ---- Pairing ----
const invite = $('#sg-invite');
if (invite) {
  const copyButton = $('.invite-card__copy', invite);
  const changeButton = $('[data-change-code]', invite);
  attachInviteCopy(invite, () => $('[data-code-text]', invite).textContent);

  changeButton.addEventListener('click', async () => {
    invite.classList.add('invite-card--busy');
    invite.setAttribute('aria-busy', 'true');
    copyButton.disabled = changeButton.disabled = true;
    await new Promise((resolve) => setTimeout(resolve, 1200));
    const code = Array.from({ length: 8 }, () => PAIR_CODE_ALPHABET[Math.floor(Math.random() * PAIR_CODE_ALPHABET.length)]).join('');
    const [left, right] = $$('.invite-card__half', invite);
    left.textContent = code.slice(0, 4);
    right.textContent = code.slice(4);
    $('[data-code-text]', invite).textContent = formatPairCode(code);
    invite.classList.remove('invite-card--busy');
    invite.removeAttribute('aria-busy');
    copyButton.disabled = changeButton.disabled = false;
    toast('Đã đổi mã ghép đôi.');
  });
}

$$('.code-entry__input').forEach((input) => attachPairCodeInput(input));
$$('[data-sg-date]').forEach((fieldset) => mountDateInput(fieldset));

const letters = $('#sg-letters');
const letterTemplates = letters ? $$('.letter', letters).map((letter) => letter.cloneNode(true)) : [];
letters?.addEventListener('click', (event) => {
  const letter = event.target.closest('[data-answer]')?.closest('.letter');
  if (!letter) return;
  letter.classList.add('letter--leaving');
  letter.addEventListener('animationend', () => letter.remove(), { once: true });
});
$('#sg-restore-letters')?.addEventListener('click', () =>
  letters.replaceChildren(...letterTemplates.map((letter) => letter.cloneNode(true))),
);

$('#sg-replay-seal')?.addEventListener('click', () => {
  const seal = $('#sg-couple');
  seal.classList.remove('couple-seal--just-paired');
  void seal.offsetWidth; // restart the animation
  seal.classList.add('couple-seal--just-paired');
});

// ---- Status postscripts (fake server: nothing is sent) ----
function mountPostscriptExamples() {
  const HOUR = 3600 * 1000;
  const now = () => new Date();
  const status = (content, hoursAgo = 0) => {
    const setAt = new Date(Date.now() - hoursAgo * HOUR);
    return { content, setAt: setAt.toISOString(), expiresAt: new Date(setAt.getTime() + 24 * HOUR).toISOString() };
  };
  // Same answers as PUT /api/statuses/me (BR-ST-1), after a short wait.
  const fakeSave = (content) =>
    new Promise((resolve, reject) =>
      setTimeout(() => {
        const text = normalizeText(content);
        if (!text) reject(new ApiError(400, 'VALIDATION_ERROR', 'Dữ liệu không hợp lệ.', { content: 'Không được để trống.' }));
        else if (textLength(text) > STATUS_MAX_LENGTH) reject(new ApiError(400, 'VALIDATION_ERROR', 'Dữ liệu không hợp lệ.', { content: `Tối đa ${STATUS_MAX_LENGTH} ký tự.` }));
        else resolve(status(text));
      }, 700),
    );
  const fakeClear = () => new Promise((resolve) => setTimeout(resolve, 400));
  const mine = { mine: true, onSave: fakeSave, onClear: fakeClear };
  const slot = (key) => $(`[data-sg-postscript="${key}"]`);
  const mount = (key, options) => mountPostscript(slot(key), { now: now().toISOString(), ...options });

  mount('seal-mine', { ...mine, status: status('Đang ở thư viện, tối gọi nhé', 3) });
  const sealPartner = mount('seal-partner', { name: 'Khoa', status: status('Ừ, 9 giờ nhé. Nhớ mang áo khoác', 9) });
  const partnerLines = ['Mưa to quá, về muộn chút nha', 'Đang nấu chè đậu đỏ cho em', 'Nhớ em'];
  let partnerLine = 0;
  $('#sg-seal-partner-write').addEventListener('click', () =>
    sealPartner.update(status(partnerLines[partnerLine++ % partnerLines.length]), now().toISOString()),
  );
  $('#sg-seal-partner-expire').addEventListener('click', () => sealPartner.update(null, now().toISOString()));

  mount('mine-empty', mine);
  const still = { focus: false }; // static examples must not grab focus on load
  mount('mine-near', mine).edit('Hôm nay mình bận cả ngày, tối về muộn nên đừng chờ', still);
  mount('mine-over', mine).edit('Hôm nay mình bận cả ngày, tối về muộn nên đừng chờ cơm nhé em ơi', still);
  const withError = mount('mine-error', mine);
  withError.edit('', still);
  withError.showErrors(new ApiError(400, 'VALIDATION_ERROR', 'Dữ liệu không hợp lệ.', { content: 'Không được để trống.' }), still);
  mount('mine-set', { ...mine, status: status('Đi làm về ghé mua bánh mì', 1) });
  mount('mine-locked', { ...mine, locked: true, status: status('Đang ở quê với ngoại', 5) });

  mount('age-0', { name: 'Khoa', status: status('Vừa tan ca, đang về', 0) });
  mount('age-12', { name: 'Khoa', status: status('Vừa tan ca, đang về', 12) });
  mount('age-23', { name: 'Khoa', status: status('Vừa tan ca, đang về', 23) });
  mount('partner-empty', { name: 'Khoa' });

  // Each replay mounts a fresh line in the stage, then triggers one motion.
  const stage = $('#sg-motion-stage');
  const freshStage = (options) => {
    const root = el('div', { dataset: { sgPostscript: 'motion' } });
    stage.replaceChildren(root);
    return mountPostscript(root, { now: now().toISOString(), ...options });
  };
  freshStage({ ...mine, status: status('Đang ở thư viện, tối gọi nhé', 2) });
  const motions = {
    opening: () => {
      freshStage(mine);
      $('[data-role="edit"]', stage).click();
    },
    drying: () => {
      const line = freshStage({ ...mine, onSave: (content) => Promise.resolve(status(normalizeText(content))) });
      line.edit('Đang ở thư viện, tối gọi nhé');
      $('.postscript__form', stage).requestSubmit();
    },
    writing: () => freshStage({ name: 'Khoa' }).update(status('Mưa to quá, về muộn chút nha'), now().toISOString()),
    erasing: () => {
      freshStage({ ...mine, onClear: () => Promise.resolve(), status: status('Đang ở thư viện, tối gọi nhé', 2) });
      $('[data-role="clear"]', stage).click();
    },
    evaporating: () => freshStage({ name: 'Khoa', status: status('Ừ, 9 giờ nhé', 23.9) }).update(null, now().toISOString()),
  };
  $$('[data-sg-motion]').forEach((button) => button.addEventListener('click', () => motions[button.dataset.sgMotion]()));
}

// ---- Diary pages (fake server: nothing is sent) ----
function mountDiaryExamples() {
  const MINUTE = 60 * 1000;
  const at = (minutesAgo) => new Date(Date.now() - minutesAgo * MINUTE).toISOString();
  let nextId = 100;
  const page = (content, { mine = false, minutesAgo = 60, left = null, savedItemId = null, draft = false } = {}) => ({
    id: nextId++,
    mine,
    authorName: mine ? 'Linh' : 'Khoa',
    content,
    writtenAt: at(minutesAgo),
    state: draft ? 'DRAFT' : left == null ? 'PUBLISHED' : 'EDITABLE',
    editableUntil: left == null ? null : new Date(Date.now() + left).toISOString(),
    editRemainingMs: left,
    savedItemId,
  });
  const copy = (content, { title = null, sourceExists = true, minutesAgo = 3000 } = {}) => ({
    id: nextId++,
    sourceType: 'DIARY_ENTRY',
    sourceId: nextId,
    authorName: 'Khoa',
    title,
    content,
    writtenAt: at(minutesAgo),
    savedAt: at(5),
    sourceExists,
  });
  const wait = (ms, value) => new Promise((resolve) => setTimeout(() => resolve(value), ms));
  // Same answers as POST / PATCH /api/diary-entries (BR-DI-1).
  const validate = (content) => {
    const text = normalizeText(content);
    if (!text) throw new ApiError(400, 'VALIDATION_ERROR', 'Dữ liệu không hợp lệ.', { content: 'Không được để trống.' });
    if (textLength(text) > DIARY_MAX_LENGTH) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Dữ liệu không hợp lệ.', { content: `Tối đa ${DIARY_MAX_LENGTH} ký tự.` });
    }
    return text;
  };
  const fake = {
    // Like the server, the answer carries the time left now, not the time left when first loaded.
    onEdit: (entry, content) =>
      wait(600).then(() => ({
        ...entry,
        content: validate(content),
        editRemainingMs: entry.editableUntil ? Date.parse(entry.editableUntil) - Date.now() : null,
      })),
    onWithdraw: () => wait(400),
    // Same answers as POST /publish, /redraft, /submit (BR-DI-7, BR-DI-8).
    onPublish: (entry) => wait(400, { ...entry, state: 'PUBLISHED', editableUntil: null, editRemainingMs: null }),
    onRedraft: (entry) => wait(400, { ...entry, state: 'DRAFT', editableUntil: null, editRemainingMs: null }),
    onSubmit: (entry, content) =>
      wait(500).then(() => ({
        ...entry,
        content: validate(content),
        state: 'EDITABLE',
        writtenAt: now(),
        editableUntil: new Date(Date.now() + 5 * MINUTE).toISOString(),
        editRemainingMs: 5 * MINUTE,
      })),
    onToggleSave: (entry, save) => wait(400, save ? nextId++ : null),
    onUnsave: () => wait(400),
    // Like the diary page: the text joins the unsent text and the composer's writer opens.
    onCopyToDraft: (text) => {
      unsent = unsent.trim() ? `${unsent.trimEnd()}\n\n${text}` : text;
      showComposer();
      openComposer();
    },
  };
  const now = () => new Date().toISOString();
  const mount = (data, options = {}) => mountEntry(data, { now: now(), ...fake, ...options });
  const slot = (key) => $(`[data-sg-diary="${key}"]`);
  // A list item whose page takes itself out of the list once withdrawn or unsaved, and comes back
  // in the same place after Viết lại / Đăng (the diary page moves it to the other list instead).
  const listed = (data, options) => {
    const li = el('li');
    const show = (entry, extra = {}) => {
      const controller = mount(entry, { ...options, ...extra, onRemoved: () => li.remove(), onMoved: (next) => show(next, next.state === 'DRAFT' ? { edit: true } : { fresh: true }) });
      li.replaceChildren(controller.node);
      if (entry.state === 'DRAFT' && extra.edit) controller.edit();
    };
    show(data);
    return li;
  };

  const timeline = slot('timeline');
  timeline.append(
    listed(page('Tối nay đi ăn bánh tráng nướng, Khoa làm rơi nguyên cái vào áo mình. Cười suốt đường về.', { mine: true, minutesAgo: 1, left: 222 * 1000 })),
    listed(page('Chiều nay mưa bất chợt, hai đứa trú dưới mái hiên tiệm sách cũ gần trường. Ước gì lần nào mưa cũng được như vậy.', { minutesAgo: 140 })),
    listed(page('Sáng nay em gửi ảnh cốc cà phê muối, bảo là nhớ cái quán hồi mới quen.\nMình nhớ cả cái ghế gỗ bị lung lay.', { minutesAgo: 1500, savedItemId: 7 })),
    listed(page('Đi dạo hồ Xuân Hương, gió lạnh mà vui.', { mine: true, minutesAgo: 2900 })),
  );

  // The composer opens the writer; Viết adds a fresh page at the top, Lưu nháp adds it to "Đang viết".
  const composer = $('#sg-composer');
  let unsent = '';
  const showComposer = () => {
    composer.classList.toggle('composer--draft', unsent.trim() !== '');
    $('#sg-composer-text').textContent = unsent.trim() ? unsent : 'Viết vài dòng cho Khoa đọc…';
  };
  let composing = null;
  const openComposer = () => {
    if (composing) return;
    // Like diary.js: a sent text empties the draft; a closed writer keeps what was left in it.
    const post = (label, show) => async (value, button) => {
      try {
        const content = await withBusy(button, label, () => wait(500).then(() => validate(value)));
        composing = null;
        unsent = '';
        writer.close();
        showComposer();
        show(content);
      } catch (error) {
        writer.showErrors(error);
      }
    };
    const writer = openDiaryWriter({
      title: formatLetterDay(new Date()),
      label: 'Viết trang mới',
      text: unsent,
      placeholder: 'Viết vài dòng cho Khoa đọc…',
      signature: 'Bạn',
      actions: [
        {
          label: 'Lưu nháp',
          icon: 'i-check',
          variant: 'secondary',
          run: post('Đang lưu', (content) => {
            slot('drafts').prepend(listed(page(content, { mine: true, minutesAgo: 0, draft: true }), { fresh: true }));
            toast('Đã lưu nháp vào Đang viết.');
          }),
        },
        {
          label: 'Viết',
          icon: 'i-quill',
          variant: 'primary',
          submit: true,
          run: post('Đang ghi', (content) => {
            timeline.prepend(listed(page(content, { mine: true, minutesAgo: 0, left: 5 * MINUTE }), { fresh: true }));
            toast('Đã viết trang mới.');
          }),
        },
      ],
      onClose: (value) => {
        if (composing !== writer) return;
        composing = null;
        unsent = value;
        showComposer();
      },
    });
    composing = writer;
  };
  composer.addEventListener('click', openComposer);

  const longText =
    'Hôm nay là ngày đầu tiên hai đứa nấu ăn chung. Khoa rửa rau, mình thái thịt, cuối cùng nồi canh mặn chát mà vẫn ăn hết. Sau đó đi bộ ra công viên, ngồi đếm máy bay bay qua đến tận khuya, kể chuyện hồi nhỏ ở quê.';
  // About 5 000 characters (limits.diary-content), paragraphs, and one word too long for a line.
  const paragraphs = [
    'Hôm nay là ngày đầu tiên hai đứa nấu ăn chung ở căn phòng nhỏ. Khoa rửa rau, mình thái thịt, cuối cùng nồi canh mặn chát mà vẫn ăn hết, vừa ăn vừa cười.',
    'Chiều đi bộ ra công viên gần nhà, ngồi trên băng ghế đá đếm máy bay bay qua. Khoa kể chuyện hồi nhỏ ở quê, những buổi trưa trốn ngủ đi bắt chuồn chuồn, bị mẹ cầm roi đuổi khắp xóm.',
    'Mình thì kể về bà ngoại, người dạy mình viết nhật ký từ năm lớp ba. Bà bảo: chuyện vui viết ra thì nhớ lâu, chuyện buồn viết ra thì nhẹ lòng.',
  ];
  const veryLong = `${Array.from({ length: 12 }, (_, i) => paragraphs[i % paragraphs.length]).join('\n\n')}\n\nhahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahahaha\n\n${Array.from({ length: 14 }, (_, i) => paragraphs[(i + 1) % paragraphs.length]).join(' ')}`.slice(0, DIARY_MAX_LENGTH);
  slot('long').append(
    listed(page(veryLong, { minutesAgo: 200 })),
    listed(page(paragraphs.slice(0, 2).join('\n\n'), { mine: true, minutesAgo: 400 })),
  );

  slot('drafts').append(
    listed(page('Hôm qua anh nói vội quá. Viết lại cho đàng hoàng đã rồi mới gửi em.', { mine: true, minutesAgo: 90, draft: true })),
  );
  // Sửa opens the writer: these pages only show where it starts from.
  mountEditing('editing', 'Mai nhớ mang ô nhé, trời báo chiều mưa.');
  slot('editing-draft').replaceChildren(mount(page('Hôm qua anh nói vội quá, cho anh xin lỗi nhé.', { mine: true, minutesAgo: 30, draft: true })).node);
  mountEditing('edit-error', 'Xóa hết chữ rồi bấm Lưu thay đổi.');
  mountEditing('edit-closed', 'Thêm một dòng nữa cho trang này…', {
    onEdit: () =>
      wait(300).then(() => {
        throw new ApiError(409, 'DIARY_EDIT_WINDOW_CLOSED', 'Trang này đã quá 5 phút nên không sửa được nữa.');
      }),
  });
  slot('locked').append(mount(page('Hôm nay trời đẹp, đi chợ hoa với mẹ.', { minutesAgo: 600 }), { locked: true }).node);
  slot('locked-draft').append(mount(page('Đang viết dở thì tạm ngưng.', { mine: true, minutesAgo: 600, draft: true }), { locked: true }).node);
  slot('compact').append(
    el('li', {}, mount(page(longText, { minutesAgo: 30 }), { compact: true }).node),
    el('li', {}, mount(page('Đi dạo hồ Xuân Hương, gió lạnh mà vui.', { mine: true, minutesAgo: 2, left: 3 * MINUTE }), { compact: true }).node),
  );
  slot('saved').append(mount(copy('Chiều nay mưa bất chợt, hai đứa trú dưới mái hiên tiệm sách cũ gần trường.')).node);
  slot('saved-orphan').append(
    mount(copy('Hôm đó anh đã đứng chờ em gần một tiếng dưới mưa.', { title: 'Chuyện hôm sinh nhật', sourceExists: false })).node,
  );

  function mountEditing(key, text, options = {}) {
    const controller = mount(page(text, { mine: true, minutesAgo: 2, left: 3 * MINUTE }), options);
    slot(key).replaceChildren(controller.node);
    return controller;
  }

  // Each replay mounts a fresh page on the stage, then triggers one motion.
  const stage = slot('stage');
  const onStage = (data, options) => {
    stage.replaceChildren(listed(data, options));
    return stage;
  };
  onStage(page('Đi dạo hồ Xuân Hương, gió lạnh mà vui.', { mine: true, minutesAgo: 1, left: 4 * MINUTE }));
  const motions = {
    drying: () => onStage(page('Đi dạo hồ Xuân Hương, gió lạnh mà vui.', { mine: true, minutesAgo: 4.95, left: 3000 })),
    fresh: () => onStage(page('Đi dạo hồ Xuân Hương, gió lạnh mà vui.', { mine: true, minutesAgo: 0, left: 5 * MINUTE }), { fresh: true }),
    arriving: () => onStage(page(longText, { minutesAgo: 5 }), { arriving: true }),
    leaving: async () => {
      onStage(page('Đi dạo hồ Xuân Hương, gió lạnh mà vui.', { mine: true, minutesAgo: 1, left: 4 * MINUTE }), {
        onWithdraw: () => Promise.resolve(),
      });
      $('[data-role="withdraw"]', stage).click();
      $('dialog .btn--danger')?.click(); // confirm the dialog: the replay is about the motion
    },
  };
  $$('[data-sg-diary-motion]').forEach((button) => button.addEventListener('click', () => motions[button.dataset.sgDiaryMotion]()));
}

// ---- Feedback ----
$('#sg-toast')?.addEventListener('click', () => toast('Đã lưu trang nhật ký.'));
$('#sg-toast-error')?.addEventListener('click', () => toast('Không lưu được. Thử lại sau ít phút.', { type: 'error' }));
$('#sg-dialog')?.addEventListener('click', async () => {
  const ok = await confirmDialog({
    title: 'Bỏ lưu trang này?',
    message: 'Bản gốc đã bị xóa. Bỏ lưu thì trang này mất hẳn, không lấy lại được.',
    confirmLabel: 'Bỏ lưu',
    cancelLabel: 'Giữ lại',
    danger: true,
    confirmIcon: 'i-trash',
  });
  toast(ok ? 'Đã bỏ lưu.' : 'Vẫn giữ trang này.');
});

// ---- Star gifts in a modal ----
const SG_GIFTS = [
  { id: 1, direction: 'RECEIVED', amount: 3, message: 'Cảm ơn vì đã đợi mình tan ca, dù trời mưa to và quán đã đóng cửa từ lâu.', createdAt: '2026-11-21T13:41:00Z' },
  { id: 2, direction: 'GIVEN', amount: 10, message: 'Sinh nhật vui nhé.', createdAt: '2026-11-20T01:05:00Z' },
];
const SG_NAMES = { me: 'Linh', partner: 'Khoa' };
$$('[data-sg-gift]').forEach((row) =>
  row.addEventListener('click', () => openGiftLetter(SG_GIFTS[Number(row.dataset.sgGift)], SG_NAMES)),
);
$('#sg-modal')?.addEventListener('click', () => openGiftLetter(SG_GIFTS[0], SG_NAMES));

// ---- Tabs ----
$$('[role="tablist"]').forEach((list) => {
  const tabs = $$('[role="tab"]', list);
  tabs.forEach((tab) =>
    tab.addEventListener('click', () => {
      tabs.forEach((t) => {
        const selected = t === tab;
        t.setAttribute('aria-selected', String(selected));
        t.tabIndex = selected ? 0 : -1;
      });
    }),
  );
  list.addEventListener('keydown', (event) => {
    const index = tabs.indexOf(document.activeElement);
    if (index < 0 || !['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
    const next = tabs[(index + (event.key === 'ArrowRight' ? 1 : -1) + tabs.length) % tabs.length];
    next.focus();
    next.click();
  });
});

// ---- Secrets (BR-SC-15): one envelope per state, static data, buttons only show a toast ----
function mountSecretExamples() {
  const grid = $('#sg-secrets');
  if (!grid) return;
  const opened = new Date(Date.now() - 86_400_000).toISOString();
  const demo = () => toast('Ví dụ trong styleguide.');
  const handlers = { partnerName: 'Khoa', balance: 24, onOpen: demo, onRead: demo, onToggleSave: demo, onEdit: demo, onSeal: demo, onChangePrice: demo, onWithdraw: demo, onDelete: demo };
  const cards = [
    { id: 1, mine: false, status: 'SEALED', title: 'Chuyện hôm sinh nhật', price: 15 },
    { id: 2, mine: false, status: 'SEALED', price: 40 },
    { id: 3, mine: true, status: 'PRIVATE', title: 'Điều em chưa kể', content: '…' },
    { id: 4, mine: true, status: 'OPENED', title: 'Món quà bí mật', content: '…', price: 3, openedAt: opened },
  ];
  grid.append(
    el('li', { class: 'stack stack--sm secret-grid__composer' }, el('button', { type: 'button', class: 'secret-composer' }, icon('i-quill'), 'Viết Bí mật mới')),
    ...cards.map((secret) => el('li', {}, secretCard(secret, handlers))),
  );
  $('#sg-price')?.append(pricePicker({ value: 15 }).node);
}
