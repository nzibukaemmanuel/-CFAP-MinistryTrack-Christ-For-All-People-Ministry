import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { apiErrorInterceptor } from './api-error.interceptor';
import { authInterceptor } from './auth.interceptor';

const session = (token: string) => ({ success: true, timestamp: '', data: { accessToken: token, tokenType: 'Bearer', expiresInSeconds: 900,
  user: { id: '1', email: 'a@b.org', firstName: 'A', lastName: 'B', phone: null, enabled: true, mustChangePassword: false, mfaEnabled: false, roles: [], permissions: [], lastLoginAt: null, createdAt: '' } } });

describe('authInterceptor', () => {
  let client: HttpClient;
  let http: HttpTestingController;
  let auth: AuthService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([authInterceptor, apiErrorInterceptor])), provideHttpClientTesting(), provideRouter([{ path: 'login', children: [] }])],
    });
    client = TestBed.inject(HttpClient);
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    auth.login('a@b.org', 'pw').subscribe();
    http.expectOne('/api/v1/auth/login').flush(session('tok-1'));
  });

  it('attaches the bearer token to API calls but not to auth endpoints', () => {
    client.get('/api/v1/users').subscribe();
    expect(http.expectOne('/api/v1/users').request.headers.get('Authorization')).toBe('Bearer tok-1');
    client.post('/api/v1/auth/forgot-password', {}).subscribe();
    expect(http.expectOne('/api/v1/auth/forgot-password').request.headers.has('Authorization')).toBe(false);
  });

  it('refreshes once on 401 and retries the original request with the new token', () => {
    let body: unknown;
    client.get('/api/v1/users').subscribe(b => (body = b));
    http.expectOne('/api/v1/users').flush({ code: 'UNAUTHENTICATED' }, { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/v1/auth/refresh').flush(session('tok-2'));
    const retry = http.expectOne('/api/v1/users');
    expect(retry.request.headers.get('Authorization')).toBe('Bearer tok-2');
    retry.flush({ ok: true });
    expect(body).toEqual({ ok: true });
  });

  it('expires the session when the refresh itself fails', () => {
    let failed = false;
    client.get('/api/v1/users').subscribe({ error: () => (failed = true) });
    http.expectOne('/api/v1/users').flush({}, { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/v1/auth/refresh').flush({ code: 'INVALID_REFRESH_TOKEN' }, { status: 401, statusText: 'Unauthorized' });
    expect(failed).toBe(true);
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('does not try to refresh on 403 or validation errors', () => {
    let status = 0;
    client.get('/api/v1/users').subscribe({ error: e => (status = e.status) });
    http.expectOne('/api/v1/users').flush({ code: 'ACCESS_DENIED' }, { status: 403, statusText: 'Forbidden' });
    http.expectNone('/api/v1/auth/refresh');
    expect(status).toBe(403);
  });
});
