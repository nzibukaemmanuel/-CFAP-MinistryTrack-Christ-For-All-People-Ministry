import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { PersonRef } from '../ministries/ministries.api';

export type Scope = 'CHURCH' | 'MINISTRY';
export type ObjectiveStatus = 'DRAFT' | 'ACTIVE' | 'ACHIEVED' | 'CLOSED';
export type IndicatorType = 'COUNT' | 'PERCENTAGE' | 'AMOUNT' | 'MILESTONE' | 'QUALITATIVE';
export type Rating = 'NOT_MET' | 'PARTIALLY_MET' | 'MET' | 'EXCEEDED';

export interface Ref { id: string; title: string; }
export interface ObjectiveSummary {
  id: string; scope: Scope; ministryId: string | null; ministryName: string | null; parent: Ref | null; title: string; status: ObjectiveStatus;
  startDate: string; endDate: string; progressPercent?: number; indicatorCount: number; canManage: boolean;
}
export interface Measurement {
  id: string; measuredOn: string; value: number | null; rating: Rating | null; notes: string | null; activityId: string | null;
  supersedesId: string | null; superseded: boolean; by: PersonRef; at: string;
}
export interface Indicator {
  id: string; name: string; type: IndicatorType; unit: string | null; target: number | null; baseline: number; lowerIsBetter: boolean; active: boolean;
  progressPercent?: number; latest?: Measurement; measurements: Measurement[];
}
export interface ObjectiveDetail { summary: ObjectiveSummary; description: string | null; expectedOutcomes: string | null; indicators: Indicator[]; children: Ref[]; }
export interface ObjectiveForm {
  scope: Scope; ministryId: string | null; parentId: string | null; title: string; description: string | null; expectedOutcomes: string | null;
  startDate: string; endDate: string; status?: ObjectiveStatus;
}
export interface IndicatorForm { name: string; type: IndicatorType; unit: string | null; target: number | null; baseline: number | null; lowerIsBetter: boolean; active?: boolean; }
export interface MeasurementForm { measuredOn: string; value: number | null; rating: Rating | null; notes: string | null; activityId?: string | null; supersedesId?: string | null; }

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class ObjectivesApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/objectives';

  list(f: { q?: string; scope?: string; status?: string; ministryId?: string; page: number; size: number }): Observable<PageResponse<ObjectiveSummary>> {
    let params = new HttpParams().set('page', f.page).set('size', f.size);
    for (const k of ['q', 'scope', 'status', 'ministryId'] as const) if (f[k]) params = params.set(k, f[k]!);
    return this.http.get<ApiResponse<PageResponse<ObjectiveSummary>>>(this.base, { params }).pipe(unwrap());
  }
  get(id: string): Observable<ObjectiveDetail> { return this.http.get<ApiResponse<ObjectiveDetail>>(`${this.base}/${id}`).pipe(unwrap()); }
  create(body: ObjectiveForm): Observable<ObjectiveDetail> { return this.http.post<ApiResponse<ObjectiveDetail>>(this.base, body).pipe(unwrap()); }
  update(id: string, body: ObjectiveForm): Observable<ObjectiveDetail> { return this.http.put<ApiResponse<ObjectiveDetail>>(`${this.base}/${id}`, body).pipe(unwrap()); }
  setStatus(id: string, status: ObjectiveStatus): Observable<ObjectiveDetail> { return this.http.patch<ApiResponse<ObjectiveDetail>>(`${this.base}/${id}/status`, { status }).pipe(unwrap()); }
  addIndicator(id: string, body: IndicatorForm): Observable<ObjectiveDetail> { return this.http.post<ApiResponse<ObjectiveDetail>>(`${this.base}/${id}/indicators`, body).pipe(unwrap()); }
  updateIndicator(id: string, indicatorId: string, body: IndicatorForm): Observable<ObjectiveDetail> {
    return this.http.put<ApiResponse<ObjectiveDetail>>(`${this.base}/${id}/indicators/${indicatorId}`, body).pipe(unwrap());
  }
  measure(id: string, indicatorId: string, body: MeasurementForm): Observable<ObjectiveDetail> {
    return this.http.post<ApiResponse<ObjectiveDetail>>(`${this.base}/${id}/indicators/${indicatorId}/measurements`, body).pipe(unwrap());
  }
}

export const OBJECTIVE_STATUS_CLASS: Record<ObjectiveStatus, string> = {
  DRAFT: 'bg-muted/20 text-muted', ACTIVE: 'bg-brand/10 text-brand dark:text-white', ACHIEVED: 'bg-success/15 text-success', CLOSED: 'bg-muted/20 text-muted',
};
export const RATING_LABEL: Record<Rating, string> = { NOT_MET: 'Not met', PARTIALLY_MET: 'Partially met', MET: 'Met', EXCEEDED: 'Exceeded' };
