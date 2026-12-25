import { DestroyRef, inject } from '@angular/core';

/** Does something now and again every so often while the component is there and somebody can see it. One at a time. */
export function repeatedly(work: () => Promise<unknown>, millis: number) {
  let alive = true;
  inject(DestroyRef).onDestroy(() => alive = false);
  const round = async () => {
    if (!document.hidden) await work().catch(() => { /* next time */ });
    if (alive) setTimeout(round, millis);
  };
  void round();
}
