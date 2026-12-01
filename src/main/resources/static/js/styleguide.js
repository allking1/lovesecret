// /styleguide.html: mounts the shell, shows HTML samples under each example, and wires the
// interactive demos to the real shared modules (form, dialog, toast).

import { mountShell } from './shell.js';
import { el, icon, $, $$ } from './dom.js';
import { attachCounters, attachPasswordToggles, showFieldErrors, clearFieldErrors, withBusy } from './form.js';
import { confirmDialog } from './dialog.js';
import { toast } from './toast.js';
import { PAIR_CODE_ALPHABET, formatPairCode } from './format.js';
import { attachPairCodeInput } from './pair-code-input.js';
import { attachInviteCopy } from './invite-card.js';
import { ApiError } from './api.js';
import { mountPostscript, STATUS_MAX_LENGTH } from './postscript.js';
import { normalizeText, textLength } from './text.js';

const shell = mountShell({ variant: 'app', user: { displayName: 'Linh' } });
shell.setUnread(3);

// Postscripts are built by JS, so mount them before the HTML samples are read from the page.
mountPostscriptExamples();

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
