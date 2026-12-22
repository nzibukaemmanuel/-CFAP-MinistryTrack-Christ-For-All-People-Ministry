import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { firstValueFrom, isObservable, Observable } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { authGuard, guestGuard, permissionGuard } from './auth.guards';

function setup(user: { mustChangePassword?: boolean; permissions?: string[] } | null, mfaSetupRequired = false) {
  const mfaSetup = signal(mfaSetupRequired);
  const current = signal(user as never);
  TestBed.configureTestingModule({
    providers: [provideRouter([]), { provide: AuthService, useValue: {
      ready: signal(true), mfaSetupRequired: () => mfaSetup(), user: current, isAuthenticated: () => current() !== null,
      hasAnyPermission: (p: string[]) => p.length === 0 || p.some(x => (user?.permissions ?? []).includes(x)),
    } }],
  });
  return TestBed.inject(Router);
}

const run = async (guard: typeof authGuard, route = {} as ActivatedRouteSnapshot, url = '/users') => {
  const r = TestBed.runInInjectionContext(() => guard(route, { url } as RouterStateSnapshot));
  return isObservable(r) ? firstValueFrom(r as Observable<boolean | UrlTree>) : r;
};

describe('route guards', () => {
  it('authGuard sends anonymous users to /login with returnUrl', async () => {
    const router = setup(null);
    const result = await run(authGuard) as UrlTree;
    expect(router.serializeUrl(result)).toBe('/login?returnUrl=%2Fusers');
  });

  it('authGuard lets signed-in users through', async () => {
    setup({ permissions: [] });
    expect(await run(authGuard)).toBe(true);
  });

  it('authGuard sends people who must set up two-step sign-in to the Security page, and only lets them stay there', async () => {
    const router = setup({ permissions: [] }, true);
    expect(router.serializeUrl(await run(authGuard) as UrlTree)).toBe('/security');
    expect(await run(authGuard, {} as ActivatedRouteSnapshot, '/security')).toBe(true);
  });

  it('authGuard forces the change-password page for temporary passwords', async () => {
    const router = setup({ mustChangePassword: true });
    expect(router.serializeUrl(await run(authGuard) as UrlTree)).toBe('/change-password');
    expect(await run(authGuard, {} as ActivatedRouteSnapshot, '/change-password')).toBe(true);
  });

  it('guestGuard redirects signed-in users away from /login', async () => {
    const router = setup({ permissions: [] });
    expect(router.serializeUrl(await run(guestGuard) as UrlTree)).toBe('/overview');
  });

  it('permissionGuard allows only users holding a required permission', async () => {
    const router = setup({ permissions: ['USER_MANAGE'] });
    const route = { data: { permissions: ['USER_MANAGE'] } } as unknown as ActivatedRouteSnapshot;
    expect(await run(permissionGuard, route)).toBe(true);
    const denied = { data: { permissions: ['AUDIT_VIEW'] } } as unknown as ActivatedRouteSnapshot;
    expect(router.serializeUrl(await run(permissionGuard, denied) as UrlTree)).toBe('/forbidden');
  });
});
