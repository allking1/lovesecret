// Cherry petals falling without end over the welcome page. Decoration only: the layer is
// aria-hidden and ignores the mouse, and visitors who ask for reduced motion get no petals.
// Each petal is three nested boxes so the motions add up: the outer one falls, the middle one
// sways sideways and turns, the petal itself flutters (.petal-fall__… in components.css).

import { el, icon } from '/js/dom.js';

/** About one petal per this many pixels of window width, within MIN_PETALS…MAX_PETALS. */
const PX_PER_PETAL = 80;
const MIN_PETALS = 8;
const MAX_PETALS = 18;

/**
 * Fill the layer with petals and show it.
 * @param {HTMLElement} layer the empty `.petal-fall` element
 */
export function mountFallingPetals(layer) {
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const count = Math.min(MAX_PETALS, Math.max(MIN_PETALS, Math.round(window.innerWidth / PX_PER_PETAL)));
  layer.replaceChildren(...Array.from({ length: count }, (_, index) => petal(index, count)));
  layer.hidden = false;
}

function petal(index, count) {
  const fall = between(10, 18);
  // .petal-fall__art comes after .icon in components.css, so its own size wins.
  const art = icon('petal-fall', { className: `petal-fall__art${index % 3 === 0 ? ' petal-fall__art--light' : ''}` });
  const node = el('span', { class: 'petal-fall__petal' }, el('span', { class: 'petal-fall__sway' }, art));
  setVars(node, {
    // Spread across the width: one slot per petal, a random spot inside it.
    '--petal-x': `${((index + Math.random()) / count) * 100}%`,
    '--petal-size': `${between(12, 22)}px`,
    '--petal-fall': `${fall}s`,
    // Negative: already partway down when the page opens, so the sky is never empty.
    '--petal-delay': `${-between(0, fall)}s`,
    '--petal-sway': `${between(18, 56) * sign()}px`,
    '--petal-sway-time': `${between(2.6, 4.6)}s`,
    '--petal-spin': `${between(90, 300) * sign()}deg`,
    '--petal-flip-time': `${between(1.2, 2.8)}s`,
  });
  return node;
}

function setVars(node, vars) {
  for (const [name, value] of Object.entries(vars)) node.style.setProperty(name, value);
}

function between(min, max) {
  return min + Math.random() * (max - min);
}

function sign() {
  return Math.random() < 0.5 ? -1 : 1;
}
