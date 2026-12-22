import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export interface DepartmentRow { id: string; name: string; purpose?: string; leader?: string; memberCount: number; myStatus?: 'MEMBER' | 'PENDING' | null; }
export interface MyRequest { id: string; ministryId: string; ministry: string; status: 'PENDING' | 'APPROVED' | 'DECLINED' | 'CANCELLED'; message?: string; decisionNote?: string; createdAt: string; decidedAt?: string; }
export interface IncomingRequest { id: string; ministryId: string; ministry: string; person: string; email: string; message?: string; createdAt: string; }

export interface DepartmentMembership { ministryId: string; name: string; role: string; joinedOn: string; }
export interface AttendanceRow { activityId: string; activity: string; department: string; date: string; present: boolean; }
export interface Participation { departments: DepartmentMembership[]; sessionsAttended: number; sessionsRecorded: number; recent: AttendanceRow[]; }

@Injectable({ providedIn: 'root' })
export class MembershipApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/membership';

  me(): Observable<Participation> { return this.http.get<ApiResponse<Participation>>(`${this.base}/me`).pipe(map(r => r.data)); }
  departments(): Observable<DepartmentRow[]> { return this.http.get<ApiResponse<DepartmentRow[]>>(`${this.base}/departments`).pipe(map(r => r.data)); }
  mine(): Observable<MyRequest[]> { return this.http.get<ApiResponse<MyRequest[]>>(`${this.base}/requests/mine`).pipe(map(r => r.data)); }
  request(ministryId: string, message: string): Observable<MyRequest> {
    return this.http.post<ApiResponse<MyRequest>>(`${this.base}/requests`, { ministryId, message: message || null }).pipe(map(r => r.data));
  }
  cancel(id: string): Observable<MyRequest> { return this.http.post<ApiResponse<MyRequest>>(`${this.base}/requests/${id}/cancel`, {}).pipe(map(r => r.data)); }
  incoming(page: number, size: number): Observable<PageResponse<IncomingRequest>> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<ApiResponse<PageResponse<IncomingRequest>>>(`${this.base}/requests/incoming`, { params }).pipe(map(r => r.data));
  }
  decide(id: string, decision: 'APPROVE' | 'DECLINE', note?: string): Observable<void> {
    return this.http.post<ApiResponse<void>>(`${this.base}/requests/${id}/decision`, { decision, note: note || null }).pipe(map(() => undefined));
  }
}
