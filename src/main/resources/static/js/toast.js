// Short messages after an action ("Đã tặng 3 sao cho Khoa."). Not for form errors: those stay next
// to the field (js/form.js). The message names the result of the action the button named.

import { el, icon } from './dom.js';

const DURATION = { success: 4000, error: 7000 };
let region = null;

function getRegion() {
  region ??= document.querySelector('.toast-region');
  if (!region) {
    region = el('div', { class: 'toast-region', 'aria-live': 'polite' });
    document.body.append(region);
  }
  // A manual popover lives in the top layer, so a toast also shows above an open modal.
  if (!region.hasAttribute('popover')) region.setAttribute('popover', 'manual');
  return region;
}

/** Put the region on top of the top layer (above a modal opened since the last toast). */
function raise(live) {
  if (typeof live.showPopover !== 'function') return;
  if (live.matches(':popover-open')) live.hidePopover();
  live.showPopover();
}

/**
 * @param {string} message
 * @param {{type?: 'success'|'error'}} [options]
 */
export function toast(message, { type = 'success' } = {}) {
  const live = getRegion();
  raise(live);
  const item = el(
    'div',
    { class: type === 'error' ? 'toast toast--error' : 'toast', role: type === 'error' ? 'alert' : null },
    icon(type === 'error' ? 'i-alert' : 'i-check'),
    el('span', { text: message }),
  );
  // Next frame: a live region only announces content added after it is in the page.
  requestAnimationFrame(() => live.append(item));
  setTimeout(() => item.remove(), DURATION[type] ?? DURATION.success);
  return item;
}
