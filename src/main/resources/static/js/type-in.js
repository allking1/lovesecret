// Text that appears one character at a time, like ink being written (welcome page links).
// Only the CSS does the animating (.type-in__char); this module splits the text and sets each
// character's delay. Visitors who ask for reduced motion get the text as it is.

import { el } from '/js/dom.js';

/** Pause between two nodes, counted in characters. */
const PAUSE_STEPS = 4;

/**
 * Write the nodes' text in, one character after another, the nodes in order.
 * The accessible name stays the whole text (aria-label); the per-character spans are hidden.
 * Sets --type-in-done on each node: when its last character has appeared.
 * @param {Element[]} nodes elements holding plain text only (e.g. links)
 * @param {{start?: number, step?: number}} [options] ms before the first character, ms between characters
 */
export function typeIn(nodes, { start = 300, step = 90 } = {}) {
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  let index = 0;
  for (const node of nodes) {
    const text = node.textContent.trim();
    node.setAttribute('aria-label', text);
    const chars = graphemes(text).map((char) => {
      const span = el('span', { class: 'type-in__char', text: char });
      span.style.setProperty('--type-in-delay', `${start + index * step}ms`);
      index += 1;
      return span;
    });
    node.replaceChildren(el('span', { 'aria-hidden': 'true' }, chars));
    node.style.setProperty('--type-in-done', `${start + index * step}ms`);
    index += PAUSE_STEPS;
  }
}

/** Characters as the reader sees them: a Vietnamese letter with its marks stays one piece. */
function graphemes(text) {
  if (typeof Intl.Segmenter !== 'function') return Array.from(text);
  return Array.from(new Intl.Segmenter('vi', { granularity: 'grapheme' }).segment(text), (part) => part.segment);
}
