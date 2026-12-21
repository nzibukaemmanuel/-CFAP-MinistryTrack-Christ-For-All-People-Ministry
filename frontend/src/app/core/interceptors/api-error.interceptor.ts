import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, throwError } from 'rxjs';
import { ApiError } from '../models/api.models';

/** Normalises every failed API call into the backend's ApiError shape. */
export const apiErrorInterceptor: HttpInterceptorFn = (req, next) =>
  next(req).pipe(
    catchError((err: HttpErrorResponse) => {
      const body = err.error as Partial<ApiError> | null;
      const normalised: ApiError = {
        success: false,
        status: err.status,
        code: body?.code ?? (err.status === 0 ? 'NETWORK_ERROR' : 'UNKNOWN_ERROR'),
        message: body?.message ?? (err.status === 0 ? 'Unable to reach the server.' : 'Something went wrong.'),
        fieldErrors: body?.fieldErrors ?? [],
        path: body?.path ?? req.url,
        timestamp: body?.timestamp ?? new Date().toISOString(),
      };
      return throwError(() => normalised);
    }),
  );
