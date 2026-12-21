import { ApiError } from '../../core/models/api.models';

/** Human-readable message from a normalised ApiError (or anything thrown). */
export function errorMessage(err: unknown, fallback = 'Something went wrong. Please try again.'): string {
  const e = err as Partial<ApiError> | null;
  if (e?.fieldErrors?.length) return e.fieldErrors.map(f => f.message).join(' ');
  return e?.message ?? fallback;
}
