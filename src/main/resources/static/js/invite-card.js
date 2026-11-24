// The copy button of an .invite-card (markup: /styleguide.html#ghep-doi). Copies the code as
// K7M2-QX9P, turns into a tick for 2 seconds and says so in the card's role="status" line, so
// screen readers hear it too. If the browser refuses the clipboard, an error toast says what to do.
//
//   attachInviteCopy($('#invite'), () => state.code.pairCode);

import { $, icon } from './dom.js';
import { formatPairCode } from './format.js';
import { toast } from './toast.js';

const COPIED_MS = 2000;

/**
 * @param {HTMLElement} card the .invite-card, containing .invite-card__copy and a [role="status"]
 * @param {() => string} getCode the current code, with or without the dash
 */
export function attachInviteCopy(card, getCode) {
  const button = $('.invite-card__copy', card);
  const status = $('[role="status"]', card);
  let timer;

  button.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(formatPairCode(getCode()));
    } catch {
      toast('Không sao chép được. Hãy chọn mã rồi sao chép thủ công.', { type: 'error' });
      return;
    }
    card.classList.add('invite-card--copied');
    button.replaceChildren(icon('i-check'));
    if (status) status.textContent = 'Đã sao chép mã.';
    clearTimeout(timer);
    timer = setTimeout(() => {
      card.classList.remove('invite-card--copied');
      button.replaceChildren(icon('i-copy'));
      if (status) status.textContent = '';
    }, COPIED_MS);
  });
}
