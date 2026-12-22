import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export type PostKind = 'ANNOUNCEMENT' | 'HIGHLIGHT' | 'UPDATE' | 'LIVE' | 'EVENT' | 'SERMON';
export type PostStatus = 'DRAFT' | 'PENDING' | 'PUBLISHED' | 'ARCHIVED';
export interface PortalMedia { id: string; type: 'IMAGE' | 'VIDEO' | 'AUDIO' | 'FILE'; fileName: string; contentType: string; caption?: string; size: number; }
export interface PortalPost {
  id: string; kind: PostKind; title: string; body: string; ministryId?: string; department?: string; activityId?: string; activity?: string;
  status: PostStatus; publishedAt?: string; expiresAt?: string; liveNow: boolean; liveUrl?: string; embedUrl?: string; createdBy?: string; createdAt: string; eventAt?: string; location?: string; reviewNote?: string; series?: string; speaker?: string; media: PortalMedia[];
}
export interface PortalEvent { id: string; title: string; category: string; department: string; startAt: string; endAt: string; location?: string; audience?: string; }
export interface PortalDepartment { id: string; name: string; description?: string; purpose?: string; leader?: string; }
export interface StaffEvent { id: string; title: string; department: string; status: string; startAt: string; endAt: string; visible: boolean; }
export interface PostForm { kind: PostKind; title: string; body: string; ministryId?: string | null; activityId?: string | null; expiresAt?: string | null; liveUrl?: string | null; liveNow?: boolean; eventAt?: string | null; location?: string | null; series?: string | null; speaker?: string | null; }

/** Address of a published media file (served to anyone, with range support so videos can be seeked). */
export const mediaUrl = (id: string): string => `/api/v1/public/portal/media/${id}`;

@Injectable({ providedIn: 'root' })
export class PortalApi {
  private readonly http = inject(HttpClient);
  private readonly pub = '/api/v1/public/portal';
  private readonly staff = '/api/v1/portal';

  // public
  events(): Observable<PortalEvent[]> { return this.http.get<ApiResponse<PortalEvent[]>>(`${this.pub}/events`).pipe(map(r => r.data)); }
  announcements(): Observable<PortalPost[]> { return this.http.get<ApiResponse<PortalPost[]>>(`${this.pub}/announcements`).pipe(map(r => r.data)); }
  eventPosts(): Observable<PortalPost[]> { return this.http.get<ApiResponse<PortalPost[]>>(`${this.pub}/event-posts`).pipe(map(r => r.data)); }
  highlights(): Observable<PortalPost[]> { return this.http.get<ApiResponse<PortalPost[]>>(`${this.pub}/highlights`).pipe(map(r => r.data)); }
  updates(): Observable<PortalPost[]> { return this.http.get<ApiResponse<PortalPost[]>>(`${this.pub}/updates`).pipe(map(r => r.data)); }
  search(q: string, kind: string, year: number | null, page: number, size: number): Observable<PageResponse<PortalPost>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (q.trim()) params = params.set('q', q.trim());
    if (kind) params = params.set('kind', kind);
    if (year) params = params.set('year', year);
    return this.http.get<ApiResponse<PageResponse<PortalPost>>>(`${this.pub}/search`, { params }).pipe(map(r => r.data));
  }
  searchYears(): Observable<number[]> { return this.http.get<ApiResponse<number[]>>(`${this.pub}/search/years`).pipe(map(r => r.data)); }
  departments(): Observable<PortalDepartment[]> { return this.http.get<ApiResponse<PortalDepartment[]>>(`${this.pub}/departments`).pipe(map(r => r.data)); }

  // staff
  posts(kind: string, status: string, page: number, size: number): Observable<PageResponse<PortalPost>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (kind) params = params.set('kind', kind);
    if (status) params = params.set('status', status);
    return this.http.get<ApiResponse<PageResponse<PortalPost>>>(`${this.staff}/posts`, { params }).pipe(map(r => r.data));
  }
  create(f: PostForm): Observable<PortalPost> { return this.http.post<ApiResponse<PortalPost>>(`${this.staff}/posts`, f).pipe(map(r => r.data)); }
  update(id: string, f: PostForm): Observable<PortalPost> { return this.http.put<ApiResponse<PortalPost>>(`${this.staff}/posts/${id}`, f).pipe(map(r => r.data)); }
  setStatus(id: string, action: 'publish' | 'unpublish' | 'archive'): Observable<PortalPost> {
    return this.http.post<ApiResponse<PortalPost>>(`${this.staff}/posts/${id}/${action}`, {}).pipe(map(r => r.data));
  }
  submit(id: string): Observable<PortalPost> { return this.http.post<ApiResponse<PortalPost>>(`${this.staff}/posts/${id}/submit`, {}).pipe(map(r => r.data)); }
  sendBack(id: string, note: string): Observable<PortalPost> { return this.http.post<ApiResponse<PortalPost>>(`${this.staff}/posts/${id}/return`, { note }).pipe(map(r => r.data)); }
  addMedia(postId: string, file: File, caption?: string): Observable<PortalMedia> {
    const form = new FormData();
    form.append('file', file, file.name);
    if (caption) form.append('caption', caption);
    return this.http.post<ApiResponse<PortalMedia>>(`${this.staff}/posts/${postId}/media`, form).pipe(map(r => r.data));
  }
  removeMedia(postId: string, mediaId: string): Observable<void> {
    return this.http.post<ApiResponse<void>>(`${this.staff}/posts/${postId}/media/${mediaId}/remove`, {}).pipe(map(() => undefined));
  }
  /** Staff preview of any media, including files of posts that are not published yet. */
  preview(mediaId: string): Observable<Blob> { return this.http.get(`${this.staff}/media/${mediaId}`, { responseType: 'blob' }); }
  staffEvents(): Observable<StaffEvent[]> { return this.http.get<ApiResponse<StaffEvent[]>>(`${this.staff}/events`).pipe(map(r => r.data)); }
  setVisibility(id: string, visible: boolean): Observable<void> {
    return this.http.put<ApiResponse<void>>(`${this.staff}/events/${id}/visibility`, { visible }).pipe(map(() => undefined));
  }
}
