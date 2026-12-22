import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { PersonRef } from '../ministries/ministries.api';

export type ReportStatus = 'DRAFT' | 'SUBMITTED' | 'UNDER_REVIEW' | 'APPROVED' | 'RETURNED_FOR_REVISION';
export type ReviewDecision = 'UNDER_REVIEW' | 'APPROVED' | 'RETURNED_FOR_REVISION';

export interface ReportSummary {
  id: string; activityId: string; activityTitle: string; ministryId: string; ministryName: string; versionNo: number; status: ReportStatus;
  author: PersonRef; submittedAt?: string; updatedAt?: string;
}
export interface ReportCapabilities { edit: boolean; submit: boolean; reviewAsMinistry: boolean; reviewAsChurch: boolean; newVersion: boolean; }
export interface ReviewEntry { id: string; level: 'MINISTRY' | 'CHURCH'; decision: ReviewDecision; comments?: string; reviewer: PersonRef; at: string; }
export interface VersionRef { id: string; versionNo: number; status: ReportStatus; }
export interface ReportDetail {
  summary: ReportSummary; executedOn?: string; location?: string; attendeeCount?: number; achievements?: string; expectedOutcomes?: string;
  actualOutcomes?: string; challenges?: string; lessonsLearned?: string; recommendations?: string; actualExpenditure?: number; estimatedBudget: number;
  can: ReportCapabilities; reviews: ReviewEntry[]; versions: VersionRef[];
}
export interface ReportForm {
  executedOn: string | null; location: string | null; attendeeCount: number | null; achievements: string | null; expectedOutcomes: string | null;
  actualOutcomes: string | null; challenges: string | null; lessonsLearned: string | null; recommendations: string | null; actualExpenditure: number | null;
}

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class ReportsApi {
  private readonly http = inject(HttpClient);

  list(f: { status?: string; needsMyReview?: boolean; activityId?: string; page: number; size: number }): Observable<PageResponse<ReportSummary>> {
    let params = new HttpParams().set('page', f.page).set('size', f.size);
    if (f.status) params = params.set('status', f.status);
    if (f.activityId) params = params.set('activityId', f.activityId);
    if (f.needsMyReview) params = params.set('needsMyReview', true);
    return this.http.get<ApiResponse<PageResponse<ReportSummary>>>('/api/v1/reports', { params }).pipe(unwrap());
  }
  forActivity(activityId: string): Observable<VersionRef[]> { return this.http.get<ApiResponse<VersionRef[]>>(`/api/v1/activities/${activityId}/reports`).pipe(unwrap()); }
  create(activityId: string): Observable<ReportDetail> { return this.http.post<ApiResponse<ReportDetail>>(`/api/v1/activities/${activityId}/reports`, {}).pipe(unwrap()); }
  get(id: string): Observable<ReportDetail> { return this.http.get<ApiResponse<ReportDetail>>(`/api/v1/reports/${id}`).pipe(unwrap()); }
  update(id: string, body: ReportForm): Observable<ReportDetail> { return this.http.put<ApiResponse<ReportDetail>>(`/api/v1/reports/${id}`, body).pipe(unwrap()); }
  submit(id: string): Observable<ReportDetail> { return this.http.post<ApiResponse<ReportDetail>>(`/api/v1/reports/${id}/submit`, {}).pipe(unwrap()); }
  review(id: string, decision: ReviewDecision, comments?: string): Observable<ReportDetail> {
    return this.http.post<ApiResponse<ReportDetail>>(`/api/v1/reports/${id}/review`, { decision, comments: comments ?? null }).pipe(unwrap());
  }
}

export const REPORT_STATUS_LABEL: Record<ReportStatus, string> = {
  DRAFT: 'Draft', SUBMITTED: 'Awaiting department review', UNDER_REVIEW: 'Awaiting church review', APPROVED: 'Approved', RETURNED_FOR_REVISION: 'Returned for revision',
};
export const REPORT_STATUS_CLASS: Record<ReportStatus, string> = {
  DRAFT: 'bg-muted/20 text-muted', SUBMITTED: 'bg-warning/15 text-warning', UNDER_REVIEW: 'bg-warning/15 text-warning',
  APPROVED: 'bg-success/15 text-success', RETURNED_FOR_REVISION: 'bg-danger/10 text-danger',
};
