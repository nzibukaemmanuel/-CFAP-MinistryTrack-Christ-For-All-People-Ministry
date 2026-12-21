import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { DOCUMENT } from '@angular/common';
import { Observable, catchError, map, of, tap } from 'rxjs';
import { ApiResponse, Branding } from '../models/api.models';

/** Used only until the configured branding arrives (or if the API is unreachable). */
export const DEFAULT_BRANDING: Branding = {
  appName: 'CFAP MinistryTrack',
  churchName: 'Christ For All People Ministry',
  churchAbbreviation: 'CFAP',
  primaryColor: '#1E3A8A',
  accentColor: '#B7791F',
  currency: 'RWF',
};

const HEX = /^#[0-9a-fA-F]{6}$/;

@Injectable({ providedIn: 'root' })
export class BrandingService {
  private readonly http = inject(HttpClient);
  private readonly document = inject(DOCUMENT);
  private readonly state = signal<Branding>(DEFAULT_BRANDING);

  readonly branding = this.state.asReadonly();
  readonly appName = computed(() => this.state().appName);
  readonly churchName = computed(() => this.state().churchName);
  readonly abbreviation = computed(() => this.state().churchAbbreviation);
  readonly currency = computed(() => this.state().currency);

  /** Loads branding from the backend settings table and applies it as CSS variables. */
  load(): Observable<Branding> {
    return this.http.get<ApiResponse<Branding>>('/api/v1/public/branding').pipe(
      map(r => r.data),
      catchError(() => of(DEFAULT_BRANDING)),
      tap(b => this.apply(b)),
    );
  }

  apply(b: Branding): void {
    this.state.set(b);
    const root = this.document.documentElement;
    if (HEX.test(b.primaryColor)) root.style.setProperty('--color-brand', b.primaryColor);
    if (HEX.test(b.accentColor)) root.style.setProperty('--color-accent', b.accentColor);
    this.document.title = b.appName;
  }
}
