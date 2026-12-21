import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { PersonRef } from '../ministries/ministries.api';

export type OutreachType = 'OUTREACH' | 'SPIRITUAL_DEVELOPMENT';

export interface Indicator { code: string; label: string; type: OutreachType; }
export interface OutreachRecord {
  id: string; ministryId: string; type: OutreachType; indicator: string; indicatorLabel: string; periodStart: string; periodEnd: string; quantity?: number;
  narrative?: string; narrativeHidden: boolean; confidential: boolean; activityId?: string; activityTitle?: string; submittedBy: PersonRef; createdAt: string;
  voided: boolean; voidReason?: string; canVoid: boolean;
}
export interface OutreachForm {
  type: OutreachType; indicator: string; periodStart: string; periodEnd: string; quantity: number | null; narrative: string | null; confidential: boolean; activityId: string | null;
}
export interface Total { type: OutreachType; indicator: string; label: string; quantity: number; records: number; }
export interface Summary { totals: Total[]; byMinistry: { ministryId: string; ministryName: string; indicator: string; label: string; quantity: number }[]; }

export const TYPE_LABEL: Record<OutreachType, string> = { OUTREACH: 'Outreach', SPIRITUAL_DEVELOPMENT: 'Spiritual development' };

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class OutreachApi {
  private readonly http = inject(HttpClient);

  indicators(): Observable<Indicator[]> { return this.http.get<ApiResponse<Indicator[]>>('/api/v1/outreach/indicators').pipe(unwrap()); }
  list(ministryId: string, page: number, size: number, type?: string): Observable<PageResponse<OutreachRecord>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (type) params = params.set('type', type);
    return this.http.get<ApiResponse<PageResponse<OutreachRecord>>>(`/api/v1/ministries/${ministryId}/outreach`, { params }).pipe(unwrap());
  }
  submit(ministryId: string, body: OutreachForm): Observable<OutreachRecord> { return this.http.post<ApiResponse<OutreachRecord>>(`/api/v1/ministries/${ministryId}/outreach`, body).pipe(unwrap()); }
  voidRecord(id: string, reason: string): Observable<OutreachRecord> { return this.http.post<ApiResponse<OutreachRecord>>(`/api/v1/outreach/${id}/void`, { reason }).pipe(unwrap()); }
  ministrySummary(ministryId: string): Observable<Summary> { return this.http.get<ApiResponse<Summary>>(`/api/v1/ministries/${ministryId}/outreach/summary`).pipe(unwrap()); }
  churchSummary(from?: string, to?: string): Observable<Summary> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<ApiResponse<Summary>>('/api/v1/outreach/summary', { params }).pipe(unwrap());
  }
}
