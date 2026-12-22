import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Session, User } from './auth.models';
import { AuthService } from './auth.service';

const user = (over: Partial<User> = {}): User => ({
  id: '1', email: 'a@b.org', firstName: 'Ada', lastName: 'L', phone: null, enabled: true, mustChangePassword: false, mfaEnabled: false,
  roles: ['PASTOR'], permissions: ['ACTIVITY_APPROVE'], lastLoginAt: null, createdAt: '', ...over,
});
const session = (token = 't1', u = user()): { success: boolean; data: Session; timestamp: string } =>
  ({ success: true, timestamp: '', data: { accessToken: token, tokenType: 'Bearer', expiresInSeconds: 900, user: u } });

describe('AuthService', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'login', children: [] }])] });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  it('stores the user and access token in memory after login', () => {
    auth.login('a@b.org', 'pw').subscribe();
    http.expectOne('/api/v1/auth/login').flush(session('abc'));
    expect(auth.isAuthenticated()).toBe(true);
    expect(auth.accessToken).toBe('abc');
    expect(localStorage.getItem('token')).toBeNull();
  });

  it('answers permission checks from the signed-in user', () => {
    auth.login('a@b.org', 'pw').subscribe();
    http.expectOne('/api/v1/auth/login').flush(session());
    expect(auth.hasPermission('ACTIVITY_APPROVE')).toBe(true);
    expect(auth.hasPermission('USER_MANAGE')).toBe(false);
    expect(auth.hasAnyPermission([])).toBe(true);
    expect(auth.hasAnyPermission(['USER_MANAGE', 'ACTIVITY_APPROVE'])).toBe(true);
  });

  it('shares a single refresh request between concurrent callers and sends the CSRF header', () => {
    auth.refresh().subscribe();
    auth.refresh().subscribe();
    const req = http.expectOne('/api/v1/auth/refresh');
    expect(req.request.headers.get('X-CFAP-CSRF')).toBe('1');
    req.flush(session('fresh'));
    expect(auth.accessToken).toBe('fresh');
  });

  it('restoreSession marks the app ready even when there is no session', () => {
    let result: boolean | undefined;
    auth.restoreSession().subscribe(r => (result = r));
    http.expectOne('/api/v1/auth/refresh').flush({ code: 'INVALID_REFRESH_TOKEN' }, { status: 401, statusText: 'Unauthorized' });
    expect(result).toBe(false);
    expect(auth.ready()).toBe(true);
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('logout clears local state even if the server call fails', () => {
    auth.login('a@b.org', 'pw').subscribe();
    http.expectOne('/api/v1/auth/login').flush(session());
    auth.logout().subscribe();
    http.expectOne('/api/v1/auth/logout').error(new ProgressEvent('error'));
    expect(auth.isAuthenticated()).toBe(false);
    expect(auth.accessToken).toBeNull();
  });
});
