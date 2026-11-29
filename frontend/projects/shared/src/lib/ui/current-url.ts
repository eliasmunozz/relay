import { inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { filter, map } from 'rxjs';

/** The router's current path (no query or fragment), as a signal. Call it in an injection context. */
export function currentPath() {
  const router = inject(Router);
  const path = () => router.url.split(/[?#]/)[0];
  return toSignal(
    router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      map(path),
    ),
    { initialValue: path() },
  );
}

/** True when `path` is `prefix` or below it. */
export function isUnder(path: string, prefix: string): boolean {
  return path === prefix || path.startsWith(prefix.endsWith('/') ? prefix : prefix + '/');
}
