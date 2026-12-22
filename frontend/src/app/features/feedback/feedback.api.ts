import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export type FeedbackCategory = 'SUGGESTION' | 'PROBLEM' | 'PRAISE' | 'QUESTION';
export interface FeedbackForm { category: FeedbackCategory; subject: string; message: string; anonymous: boolean; }
export interface FeedbackItem {
  id: string; category: FeedbackCategory; subject: string; message: string; status: 'NEW' | 'REVIEWED'; from?: string; createdAt: string; reviewedBy?: string; reviewedAt?: string;
}

@Injectable({ providedIn: 'root' })
export class FeedbackApi {
  private readonly http = inject(HttpClient);

  submit(f: FeedbackForm): Observable<{ id: string; message: string }> {
    return this.http.post<ApiResponse<{ id: string; message: string }>>('/api/v1/feedback', f).pipe(map(r => r.data));
  }
  list(status: string, page: number, size: number): Observable<PageResponse<FeedbackItem>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (status) params = params.set('status', status);
    return this.http.get<ApiResponse<PageResponse<FeedbackItem>>>('/api/v1/feedback', { params }).pipe(map(r => r.data));
  }
  review(id: string): Observable<void> { return this.http.post<ApiResponse<void>>(`/api/v1/feedback/${id}/review`, {}).pipe(map(() => undefined)); }
}
