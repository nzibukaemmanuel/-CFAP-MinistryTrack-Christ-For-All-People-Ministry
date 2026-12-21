import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/**
 * UX-only mirror of the backend PasswordPolicy so users get instant feedback. The backend remains the authority
 * (and is the only place the rule is enforced).
 */
export const passwordPolicy: ValidatorFn = (c: AbstractControl): ValidationErrors | null => {
  const v = (c.value as string) ?? '';
  if (!v) return null;
  const ok = v.length >= 10 && /[A-Z]/.test(v) && /[a-z]/.test(v) && /\d/.test(v);
  return ok ? null : { passwordPolicy: true };
};

export const PASSWORD_HINT = 'At least 10 characters with upper-case, lower-case and a digit.';

export function matchesControl(otherName: string): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const other = c.parent?.get(otherName);
    return other && c.value !== other.value ? { mismatch: true } : null;
  };
}
