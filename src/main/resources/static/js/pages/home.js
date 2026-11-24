// Home page (index.html). Visitors see the welcome page; signed-in users their home page, which
// for now only says they are not paired yet (pairing and the feature summaries come in later slices).

import { mountShell } from '/js/shell.js';
import { $, el, icon } from '/js/dom.js';
import { getCurrentUser } from '/js/session.js';

const main = $('#main');

try {
  const me = await getCurrentUser();
  if (me) showHome(me);
  else showWelcome();
} catch (error) {
  showLoadError(error);
}

function showWelcome() {
  mountShell({ variant: 'auth' });
  $('#welcome').hidden = false;
  main.removeAttribute('aria-busy');
}

function showHome(me) {
  // No feature navigation until the couple exists: those pages need a couple (SPEC §8).
  mountShell({ variant: 'app', active: 'home', nav: false, bell: false, user: me });
  $('#greeting').textContent = `Chào ${me.displayName},`;
  $('#dashboard').hidden = false;
  main.removeAttribute('aria-busy');
}

function showLoadError(error) {
  mountShell({ variant: 'auth' });
  main.removeAttribute('aria-busy');
  main.replaceChildren(
    el(
      'div',
      { class: 'error-state', role: 'alert' },
      icon('i-alert', { className: 'error-state__icon' }),
      el('p', { text: error.message }),
      el('button', { type: 'button', class: 'btn btn--secondary', onClick: () => location.reload() }, icon('i-refresh'), 'Thử lại'),
    ),
  );
}
