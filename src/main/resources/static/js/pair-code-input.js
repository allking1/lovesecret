// Typing a partner's pair code (BR-PC-1) into a .code-entry:
//
//   <div class="code-entry">
//     <input class="input code-entry__input" id="code" name="pairCode" …>
//     <div class="code-entry__progress" aria-hidden="true"></div>
//   </div>
//   const entry = attachPairCodeInput($('#code'));
//   entry.getCode();     // "K7M2QX9P" (normalized, what the API expects)
//   entry.isComplete();  // true once 8 valid characters are in
//
// While typing: upper case, a dash after the 4th character, spaces/dashes/punctuation dropped,
// pasting "k7m2 qx9p" or "K7M2-QX9P" works, at most 8 characters. The caret stays after the
// character just typed.
//
// Letters and digits are always kept, even the look-alikes the code never uses (0 O 1 I L): the
// server answers those with a format error, which does not use up a daily send (BR-PR-6). Dropping
// them here would silently turn a mistyped code into another valid one.

import { el } from './dom.js';
import { PAIR_CODE_LENGTH, formatPairCode } from './format.js';

const GROUP = PAIR_CODE_LENGTH / 2;
const LETTER_OR_DIGIT = /[A-Z0-9]/;

/** Letters and digits only, upper-cased. */
function validChars(text) {
  return [...String(text).toUpperCase()].filter((c) => LETTER_OR_DIGIT.test(c)).join('');
}

/** "K7M2QX" → "K7M2-QX": the dash appears as soon as the second group starts. */
function display(chars) {
  return chars.length > GROUP ? `${chars.slice(0, GROUP)}-${chars.slice(GROUP)}` : chars;
}

/**
 * @param {HTMLInputElement} input the .code-entry__input
 * @returns {{getCode: () => string, isComplete: () => boolean, clear: () => void}}
 */
export function attachPairCodeInput(input) {
  const entry = input.closest('.code-entry');
  const progress = entry?.querySelector('.code-entry__progress');
  const dots = [];
  if (progress) {
    for (let i = 0; i < PAIR_CODE_LENGTH; i++) dots.push(el('span', { class: 'code-entry__dot' }));
    progress.replaceChildren(...dots);
  }

  input.setAttribute('autocomplete', 'off');
  input.setAttribute('autocapitalize', 'characters');
  input.setAttribute('spellcheck', 'false');
  input.setAttribute('inputmode', 'text');

  const getCode = () => validChars(input.value).slice(0, PAIR_CODE_LENGTH);
  const isComplete = () => getCode().length === PAIR_CODE_LENGTH;

  function render() {
    const caretChars = validChars(input.value.slice(0, input.selectionStart ?? input.value.length));
    const code = getCode();
    input.value = display(code);
    // Put the caret after the same number of valid characters as before reformatting.
    const before = Math.min(caretChars.length, code.length);
    const caret = before > GROUP || (before === GROUP && code.length > GROUP) ? before + 1 : before;
    if (document.activeElement === input) input.setSelectionRange(caret, caret);
    dots.forEach((dot, i) => dot.classList.toggle('code-entry__dot--filled', i < code.length));
    entry?.classList.toggle('code-entry--complete', code.length === PAIR_CODE_LENGTH);
  }

  input.addEventListener('input', render);
  input.addEventListener('blur', () => {
    input.value = formatPairCode(getCode());
  });
  render();

  return {
    getCode,
    isComplete,
    clear() {
      input.value = '';
      render();
    },
  };
}
