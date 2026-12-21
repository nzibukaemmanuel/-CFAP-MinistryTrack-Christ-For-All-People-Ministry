import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export interface PersonRef { id: string; name: string; }
export interface Ministry {
  id: string; name: string; description: string | null; purpose: string | null;
  categoryId: string | null; categoryName: string | null; leader: PersonRef | null;
  establishedOn: string | null; status: 'ACTIVE' | 'INACTIVE'; memberCount: number; createdAt: string;
  /** Capability hints from the server; the backend re-checks every action. */
  canManage: boolean; canManageMembers: boolean;
}
export interface Category { id: string; name: string; description: string | null; active: boolean; }
export type MemberRole = 'LEADER' | 'COORDINATOR' | 'MEMBER';
export interface Member {
  userId: string; name: string; memberRole: MemberRole; joinedOn: string; leftOn: string | null;
  email: string | null; phone: string | null;
}
export interface Candidate { id: string; name: string; email: string; }
export interface MinistryForm {
  name: string; description: string | null; purpose: string | null; categoryId: string | null; establishedOn: string | null;
}

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class MinistriesApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/ministries';

  list(p: { q?: string; status?: string; categoryId?: string; page: number; size: number }): Observable<PageResponse<Ministry>> {
    let params = new HttpParams().set('page', p.page).set('size', p.size);
    if (p.q) params = params.set('q', p.q);
    if (p.status) params = params.set('status', p.status);
    if (p.categoryId) params = params.set('categoryId', p.categoryId);
    return this.http.get<ApiResponse<PageResponse<Ministry>>>(this.base, { params }).pipe(unwrap());
  }
  get(id: string): Observable<Ministry> { return this.http.get<ApiResponse<Ministry>>(`${this.base}/${id}`).pipe(unwrap()); }
  create(body: MinistryForm & { leaderId?: string | null }): Observable<Ministry> { return this.http.post<ApiResponse<Ministry>>(this.base, body).pipe(unwrap()); }
  update(id: string, body: MinistryForm): Observable<Ministry> { return this.http.put<ApiResponse<Ministry>>(`${this.base}/${id}`, body).pipe(unwrap()); }
  updateProfile(id: string, body: { description: string | null; purpose: string | null }): Observable<Ministry> {
    return this.http.patch<ApiResponse<Ministry>>(`${this.base}/${id}/profile`, body).pipe(unwrap());
  }
  setActive(id: string, active: boolean): Observable<Ministry> { return this.http.patch<ApiResponse<Ministry>>(`${this.base}/${id}/status`, { active }).pipe(unwrap()); }
  setLeader(id: string, leaderId: string | null): Observable<Ministry> { return this.http.put<ApiResponse<Ministry>>(`${this.base}/${id}/leader`, { leaderId }).pipe(unwrap()); }
  categories(): Observable<Category[]> { return this.http.get<ApiResponse<Category[]>>('/api/v1/ministry-categories').pipe(unwrap()); }
  leaderCandidates(q: string): Observable<PersonRef[]> {
    return this.http.get<ApiResponse<PersonRef[]>>(`${this.base}/leader-candidates`, { params: { q } }).pipe(unwrap());
  }

  members(id: string, includeFormer: boolean): Observable<PageResponse<Member>> {
    return this.http.get<ApiResponse<PageResponse<Member>>>(`${this.base}/${id}/members`, { params: { includeFormer, size: 100 } }).pipe(unwrap());
  }
  addMember(id: string, userId: string, memberRole: MemberRole): Observable<Member> {
    return this.http.post<ApiResponse<Member>>(`${this.base}/${id}/members`, { userId, memberRole }).pipe(unwrap());
  }
  changeRole(id: string, userId: string, memberRole: MemberRole): Observable<Member> {
    return this.http.patch<ApiResponse<Member>>(`${this.base}/${id}/members/${userId}`, { memberRole }).pipe(unwrap());
  }
  removeMember(id: string, userId: string): Observable<void> { return this.http.delete<void>(`${this.base}/${id}/members/${userId}`); }
  memberCandidates(id: string, q: string): Observable<Candidate[]> {
    return this.http.get<ApiResponse<Candidate[]>>(`${this.base}/${id}/member-candidates`, { params: { q } }).pipe(unwrap());
  }
}
