import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';

export interface MfaStatus { enabled: boolean; requiredByPolicy: boolean; recoveryCodesLeft: number; }
export interface MfaSetup { secret: string; otpauthUri: string; qrImage: string; }

@Injectable({ providedIn: 'root' })
export class SecurityApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/auth/mfa';

  status(): Observable<MfaStatus> { return this.http.get<ApiResponse<MfaStatus>>(this.base).pipe(map(r => r.data)); }
  setup(): Observable<MfaSetup> { return this.http.post<ApiResponse<MfaSetup>>(`${this.base}/setup`, {}).pipe(map(r => r.data)); }
  confirm(code: string): Observable<string[]> { return this.http.post<ApiResponse<{ codes: string[] }>>(`${this.base}/confirm`, { code }).pipe(map(r => r.data.codes)); }
  disable(password: string, code: string): Observable<MfaStatus> { return this.http.post<ApiResponse<MfaStatus>>(`${this.base}/disable`, { password, code }).pipe(map(r => r.data)); }
  newRecoveryCodes(code: string): Observable<string[]> { return this.http.post<ApiResponse<{ codes: string[] }>>(`${this.base}/recovery-codes`, { code }).pipe(map(r => r.data.codes)); }
}
