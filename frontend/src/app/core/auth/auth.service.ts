import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, finalize, map, of, shareReplay, tap, throwError } from 'rxjs';
import { ApiResponse, PageResponse } from '../models/api.models';
import { LoginEvent, Session, User } from './auth.models';

const AUTH = '/api/v1/auth';
/** The refresh/logout cookie endpoints require this header (CSRF defence; see backend AuthController). */
const CSRF = new HttpHeaders({ 'X-CFAP-CSRF': '1' });

/**
 * Holds the signed-in user and the short-lived access token IN MEMORY only. The long-lived refresh token is an
 * HttpOnly cookie that JavaScript can never read, so XSS cannot steal a persistent credential.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly _user = signal<User | null>(null);
  private readonly _ready = signal(false);
  private readonly _mfaSetup = signal(false);
  private token: string | null = null;
  private refreshing$: Observable<Session> | null = null;

  readonly user = this._user.asReadonly();
  readonly ready = this._ready.asReadonly();
  readonly mfaSetupRequired = this._mfaSetup.asReadonly();
  readonly isAuthenticated = computed(() => this._user() !== null);
  readonly displayName = computed(() => {
    const u = this._user();
    return u ? `${u.firstName} ${u.lastName}`.trim() : '';
  });

  get accessToken(): string | null { return this.token; }

  hasPermission(permission: string): boolean {
    return this._user()?.permissions.includes(permission) ?? false;
  }

  hasAnyPermission(perms: string[]): boolean {
    return perms.length === 0 || perms.some(p => this.hasPermission(p));
  }

  /** Called once at startup: silently resumes a session from the refresh cookie, if any. */
  restoreSession(): Observable<boolean> {
    return this.refresh().pipe(
      map(() => true),
      catchError(() => of(false)),
      finalize(() => this._ready.set(true)),
    );
  }

  login(email: string, password: string): Observable<Session> {
    return this.http.post<ApiResponse<Session>>(`${AUTH}/login`, { email, password }).pipe(
      map(r => r.data), tap(s => { if (!s.mfaRequired) this.apply(s); }));
  }

  /** Second step for people with two-step sign-in: the challenge from login plus a code (or a recovery code). */
  verifyMfa(mfaToken: string, code: string): Observable<Session> {
    return this.http.post<ApiResponse<Session>>(`${AUTH}/mfa/verify`, { mfaToken, code }).pipe(map(r => r.data), tap(s => this.apply(s)));
  }

  /** Single-flight: concurrent callers share one refresh (refresh tokens rotate, so parallel calls would clash). */
  refresh(): Observable<Session> {
    if (!this.refreshing$) {
      this.refreshing$ = this.http.post<ApiResponse<Session>>(`${AUTH}/refresh`, {}, { headers: CSRF }).pipe(
        map(r => r.data),
        tap(s => this.apply(s)),
        catchError(err => { this.clear(); return throwError(() => err); }),
        finalize(() => (this.refreshing$ = null)),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
    }
    return this.refreshing$;
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${AUTH}/logout`, {}, { headers: CSRF }).pipe(
      catchError(() => of(undefined)),
      tap(() => { this.clear(); void this.router.navigate(['/login']); }),
      map(() => undefined),
    );
  }

  /** Server rejected our session for good (e.g. refresh failed): drop local state and go to sign-in. */
  expireSession(): void {
    this.clear();
    void this.router.navigate(['/login'], { queryParams: { returnUrl: this.router.url } });
  }

  changePassword(currentPassword: string, newPassword: string): Observable<Session> {
    return this.http.post<ApiResponse<Session>>(`${AUTH}/change-password`, { currentPassword, newPassword }).pipe(
      map(r => r.data), tap(s => this.apply(s)));
  }

  forgotPassword(email: string): Observable<string> {
    return this.http.post<ApiResponse<{ message: string }>>(`${AUTH}/forgot-password`, { email }).pipe(map(r => r.data.message));
  }

  resetPassword(token: string, newPassword: string): Observable<string> {
    return this.http.post<ApiResponse<{ message: string }>>(`${AUTH}/reset-password`, { token, newPassword }).pipe(map(r => r.data.message));
  }

  updateProfile(body: { firstName: string; lastName: string; phone: string | null }): Observable<User> {
    return this.http.put<ApiResponse<User>>(`${AUTH}/me`, body).pipe(map(r => r.data), tap(u => this._user.set(u)));
  }

  loginHistory(page = 0, size = 10): Observable<PageResponse<LoginEvent>> {
    return this.http.get<ApiResponse<PageResponse<LoginEvent>>>(`${AUTH}/me/login-history`, { params: { page, size } }).pipe(map(r => r.data));
  }

  private apply(s: Session): void {
    this.token = s.accessToken;
    this._mfaSetup.set(s.mfaSetupRequired === true);
    this._user.set(s.user);
  }

  private clear(): void {
    this.token = null;
    this._mfaSetup.set(false);
    this._user.set(null);
  }
}
