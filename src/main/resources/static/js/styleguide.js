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

const shell = mountShell({ variant: 'app', user: { displayName: 'Linh' } });
shell.setUnread(3);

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
