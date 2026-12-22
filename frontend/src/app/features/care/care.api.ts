import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export type CareKind = 'VISITOR_FOLLOWUP' | 'CARE_VISIT' | 'PRAYER_NEED';
export interface CareNote { id: string; author: string; note: string; createdAt: string; }
export interface CareItem {
  id: string; kind: CareKind; personName: string; contact?: string; summary: string; ownerId: string; ownerName: string; dueOn: string;
  status: 'OPEN' | 'DONE' | 'CANCELLED'; outcome?: string; createdAt: string; closedAt?: string; overdue: boolean; notes: CareNote[];
}
export interface CareForm { kind: CareKind; personName: string; contact: string | null; summary: string; ownerId: string; dueOn: string; }
export interface CareOwner { id: string; name: string; }
export const KIND_LABEL: Record<CareKind, string> = { VISITOR_FOLLOWUP: 'Visitor follow-up', CARE_VISIT: 'Care visit', PRAYER_NEED: 'Prayer need' };

@Injectable({ providedIn: 'root' })
export class CareApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/care';

  list(view: string, kind: string, page: number, size: number): Observable<PageResponse<CareItem>> {
    let params = new HttpParams().set('view', view).set('page', page).set('size', size);
    if (kind) params = params.set('kind', kind);
    return this.http.get<ApiResponse<PageResponse<CareItem>>>(this.base, { params }).pipe(map(r => r.data));
  }
  get(id: string): Observable<CareItem> { return this.http.get<ApiResponse<CareItem>>(`${this.base}/${id}`).pipe(map(r => r.data)); }
  owners(): Observable<CareOwner[]> { return this.http.get<ApiResponse<CareOwner[]>>(`${this.base}/owners`).pipe(map(r => r.data)); }
  create(f: CareForm): Observable<CareItem> { return this.http.post<ApiResponse<CareItem>>(this.base, f).pipe(map(r => r.data)); }
  update(id: string, f: CareForm): Observable<CareItem> { return this.http.put<ApiResponse<CareItem>>(`${this.base}/${id}`, f).pipe(map(r => r.data)); }
  addNote(id: string, note: string): Observable<CareItem> { return this.http.post<ApiResponse<CareItem>>(`${this.base}/${id}/notes`, { note }).pipe(map(r => r.data)); }
  close(id: string, status: 'DONE' | 'CANCELLED', outcome: string): Observable<CareItem> { return this.http.post<ApiResponse<CareItem>>(`${this.base}/${id}/close`, { status, outcome }).pipe(map(r => r.data)); }
  reopen(id: string): Observable<CareItem> { return this.http.post<ApiResponse<CareItem>>(`${this.base}/${id}/reopen`, {}).pipe(map(r => r.data)); }
}
