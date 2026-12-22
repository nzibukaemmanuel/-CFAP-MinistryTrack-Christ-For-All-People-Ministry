import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { toObservable } from '@angular/core/rxjs-interop';
import { filter, map, take } from 'rxjs';
import { AuthService } from '../auth/auth.service';

/** Waits for the startup session restore, so a page refresh does not bounce signed-in users to /login. */
const whenReady = () => {
  const auth = inject(AuthService);
  return toObservable(auth.ready).pipe(filter(Boolean), take(1));
};

/** Requires sign-in; forces the change-password page while a temporary password is in use. */
export const authGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return whenReady().pipe(map(() => {
    if (!auth.isAuthenticated()) return router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
    if (auth.user()!.mustChangePassword && !state.url.startsWith('/change-password')) {
      return router.createUrlTree(['/change-password']);
    }
    if (auth.mfaSetupRequired() && !state.url.startsWith('/security')) return router.createUrlTree(['/security']);
    return true;
  }));
};

/** Public-only pages (login etc.): signed-in users go to the app. */
export const guestGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return whenReady().pipe(map(() => (auth.isAuthenticated() ? router.createUrlTree(['/overview']) : true)));
};

/**
 * UX-level permission check from route `data.permissions` (any-of). The backend enforces the real rule;
 * this only avoids showing pages the API would reject.
 */
export const permissionGuard: CanActivateFn = route => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const required = (route.data['permissions'] as string[] | undefined) ?? [];
  return whenReady().pipe(map(() => (auth.hasAnyPermission(required) ? true : router.createUrlTree(['/forbidden']))));
};
