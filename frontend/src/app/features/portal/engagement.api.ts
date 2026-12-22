import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, shareReplay, tap } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { PortalPost } from './portal.api';

export interface Challenge { question: string; token: string; }
/** What every public form sends to prove a person is filling it in. */
export interface HumanProof { challengeToken: string; challengeAnswer: string; website: string; }
export interface SignupForm extends HumanProof { name: string; contact: string; guests: number; consent: boolean; }
export interface SignupCounts { people: number; guests: number; }
export interface PrayerForm extends HumanProof { name?: string; contact?: string; request: string; consent: boolean; }
export interface RegisterForm extends HumanProof { firstName: string; lastName: string; email: string; phone?: string; password: string; consent: boolean; }
export interface Visit { address?: string; serviceTimes?: string; mapUrl?: string; phone?: string; }
export interface SermonFacets { series: string[]; speakers: string[]; years: number[]; }
export interface Signup { id: string; name?: string; contact?: string; guests: number; createdAt: string; }
export interface SignupList { people: number; guests: number; contactsKept: boolean; items: Signup[]; }
export interface Prayer { id: string; name?: string; contact?: string; request: string; status: 'NEW' | 'PRAYING' | 'FOLLOWED_UP' | 'CLOSED'; note?: string; handledBy?: string; handledAt?: string; createdAt: string; }
export interface Registration { userId: string; name: string; email: string; phone?: string; requestedAt: string; }

@Injectable({ providedIn: 'root' })
export class EngagementApi {
  private readonly http = inject(HttpClient);
  private readonly pub = '/api/v1/public';

  challenge(): Observable<Challenge> { return this.http.get<ApiResponse<Challenge>>(`${this.pub}/challenge`).pipe(map(r => r.data)); }
  private counts$?: Observable<Record<string, number>>;
  signUp(target: 'events' | 'event-posts', id: string, f: SignupForm): Observable<SignupCounts> {
    return this.http.post<ApiResponse<SignupCounts>>(`${this.pub}/portal/${target}/${id}/signup`, f).pipe(map(r => r.data), tap(() => { this.counts$ = undefined; }));
  }
  /** How many people are coming to each event; one request is shared by every card on the page. */
  signupCounts(): Observable<Record<string, number>> {
    return this.counts$ ??= this.http.get<ApiResponse<Record<string, number>>>(`${this.pub}/portal/signup-counts`).pipe(map(r => r.data), shareReplay(1));
  }
  prayer(f: PrayerForm): Observable<void> { return this.http.post<ApiResponse<unknown>>(`${this.pub}/portal/prayer`, f).pipe(map(() => undefined)); }
  register(f: RegisterForm): Observable<void> { return this.http.post<ApiResponse<unknown>>(`${this.pub}/register`, f).pipe(map(() => undefined)); }
  visit(): Observable<Visit> { return this.http.get<ApiResponse<Visit>>(`${this.pub}/portal/visit`).pipe(map(r => r.data)); }
  sermons(f: { series: string; speaker: string; year: number | null; q: string }, page: number, size: number): Observable<PageResponse<PortalPost>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (f.series) params = params.set('series', f.series);
    if (f.speaker) params = params.set('speaker', f.speaker);
    if (f.year) params = params.set('year', f.year);
    if (f.q.trim()) params = params.set('q', f.q.trim());
    return this.http.get<ApiResponse<PageResponse<PortalPost>>>(`${this.pub}/portal/sermons`, { params }).pipe(map(r => r.data));
  }
  sermonFacets(): Observable<SermonFacets> { return this.http.get<ApiResponse<SermonFacets>>(`${this.pub}/portal/sermons/facets`).pipe(map(r => r.data)); }

  // staff
  signups(target: { activityId?: string; postId?: string }): Observable<SignupList> {
    const params = new HttpParams({ fromObject: { ...(target.activityId ? { activityId: target.activityId } : {}), ...(target.postId ? { postId: target.postId } : {}) } });
    return this.http.get<ApiResponse<SignupList>>('/api/v1/portal/signups', { params }).pipe(map(r => r.data));
  }
  prayers(status: string, page: number, size: number): Observable<PageResponse<Prayer>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (status) params = params.set('status', status);
    return this.http.get<ApiResponse<PageResponse<Prayer>>>('/api/v1/prayer', { params }).pipe(map(r => r.data));
  }
  handlePrayer(id: string, status: string, note: string): Observable<void> { return this.http.put<ApiResponse<unknown>>(`/api/v1/prayer/${id}`, { status, note: note || null }).pipe(map(() => undefined)); }
  registrations(): Observable<Registration[]> { return this.http.get<ApiResponse<Registration[]>>('/api/v1/registrations').pipe(map(r => r.data)); }
  decide(id: string, decision: 'APPROVE' | 'DECLINE'): Observable<void> { return this.http.post<ApiResponse<unknown>>(`/api/v1/registrations/${id}/decision`, { decision }).pipe(map(() => undefined)); }
}
