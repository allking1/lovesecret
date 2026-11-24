// Small DOM helpers shared by every page.
// Rule (CLAUDE.md): user data only ever enters the page as text — el() puts strings in text
// nodes, never through innerHTML. Do not pass user data as an `href`/`src` attribute either.

const SVG_NS = 'http://www.w3.org/2000/svg';
export const ICON_SPRITE = '/img/icons.svg';

/**
 * Create an element.
 *   el('button', { class: 'btn btn--primary', type: 'button', onClick: save }, icon('i-check'), 'Lưu')
 * props: `class`, `text` (textContent), `dataset` (object), `onXxx` (event listener),
 *        `true` → boolean attribute, `null`/`false` → skipped, anything else → setAttribute.
 * children: Nodes or strings (strings become text nodes); null/false are skipped; arrays are flattened.
 */
export function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props ?? {})) {
    if (value == null || value === false) continue;
    if (key === 'class') node.className = value;
    else if (key === 'text') node.textContent = value;
    else if (key === 'dataset') Object.assign(node.dataset, value);
    else if (key.toLowerCase().startsWith('on')) {
      // Handlers must be functions: a string would become an inline handler, i.e. code from data.
      if (typeof value !== 'function') throw new TypeError(`el(): ${key} must be a function`);
      node.addEventListener(key.slice(2).toLowerCase(), value);
    } else if (value === true) node.setAttribute(key, '');
    else node.setAttribute(key, String(value));
  }
  append(node, ...children);
  return node;
}

/** Append Nodes or strings (as text) to a node. */
export function append(node, ...children) {
  for (const child of children.flat(Infinity)) {
    if (child == null || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

/**
 * An icon from the sprite, hidden from screen readers (give the button an aria-label instead).
 * @param {string} name symbol id, e.g. 'i-bell'
 * @param {{size?: 'sm'|'lg', className?: string}} [options]
 */
export function icon(name, { size, className } = {}) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('class', ['icon', size && `icon--${size}`, className].filter(Boolean).join(' '));
  svg.setAttribute('aria-hidden', 'true');
  svg.setAttribute('focusable', 'false');
  const use = document.createElementNS(SVG_NS, 'use');
  use.setAttribute('href', `${ICON_SPRITE}#${name}`);
  svg.append(use);
  return svg;
}

/** Remove all children. */
export function clear(node) {
  node.replaceChildren();
  return node;
}

export const $ = (selector, root = document) => root.querySelector(selector);
export const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
