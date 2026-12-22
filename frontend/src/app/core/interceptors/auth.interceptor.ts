import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { AuthService } from '../auth/auth.service';

const isApi = (url: string) => url.startsWith('/api/');
/** Endpoints that must never carry (or retry with) a bearer token. */
const isAuthEndpoint = (url: string) =>
  /\/api\/v1\/auth\/(login|mfa\/verify|refresh|logout|forgot-password|reset-password)$/.test(url) || url.startsWith('/api/v1/public/');

const withToken = (req: HttpRequest<unknown>, token: string | null) =>
  token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;

/**
 * Adds the in-memory access token. On a 401 it refreshes the session once (single-flight) and retries the request;
 * if the refresh fails the user is sent to the sign-in page.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  if (!isApi(req.url) || isAuthEndpoint(req.url)) return next(req);

  return next(withToken(req, auth.accessToken)).pipe(
    catchError((err: HttpErrorResponse | { status: number }) => {
      if (err.status !== 401) return throwError(() => err);
      return auth.refresh().pipe(
        switchMap(session => next(withToken(req, session.accessToken))),
        catchError(refreshErr => { auth.expireSession(); return throwError(() => refreshErr); }),
      );
    }),
  );
};
