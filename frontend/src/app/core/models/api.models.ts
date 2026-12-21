/** Mirrors the backend's standard response envelopes. */
export interface ApiResponse<T> {
  success: boolean;
  data: T;
  timestamp: string;
}

export interface ApiFieldViolation {
  field: string;
  message: string;
}

export interface ApiError {
  success: false;
  status: number;
  code: string;
  message: string;
  fieldErrors: ApiFieldViolation[];
  path: string;
  timestamp: string;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface Branding {
  appName: string;
  churchName: string;
  churchAbbreviation: string;
  primaryColor: string;
  accentColor: string;
  currency: string;
}
