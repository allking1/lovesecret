// Keep a page fresh without a reload: run a task every `ms` while the tab is visible, and at once
// when the user comes back to the tab. Used by the pairing page (every 30 s) and by the bell in
// js/shell.js (the unread count, every notification.poll-interval).
//
//   const stop = everyWhileVisible(loadRequests, 30_000);
//
// Runs never overlap: the next one is scheduled after the previous one settles. A failing task is
// the task's own business (show an error state); the timer keeps going.

/**
 * @param {() => (void | Promise<void>)} task
 * @param {number} ms
 * @returns {() => void} stop
 */
export function everyWhileVisible(task, ms) {
  let timer = null;
  let running = false;
  let stopped = false;

  function schedule() {
    clearTimeout(timer);
    if (!stopped && !document.hidden) timer = setTimeout(run, ms);
  }

  async function run() {
    if (running || stopped) return;
    running = true;
    try {
      await task();
    } catch (error) {
      console.error(error);
    } finally {
      running = false;
      schedule();
    }
  }

  function onVisibilityChange() {
    if (document.hidden) clearTimeout(timer);
    else run();
  }

  document.addEventListener('visibilitychange', onVisibilityChange);
  schedule();

  return () => {
    stopped = true;
    clearTimeout(timer);
    document.removeEventListener('visibilitychange', onVisibilityChange);
  };
}
