import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';
import { PersonRef } from '../ministries/ministries.api';

export type AttendeeCategory = 'MEMBER' | 'VISITOR' | 'VOLUNTEER';

export interface AttendanceSession {
  id: string; sessionDate: string; title?: string; total: number; aggregateCount?: number; namedPresent: number; visitors: number; firstTimers: number;
  volunteers: number; notes?: string; recordedBy: PersonRef; createdAt: string; voided: boolean; voidReason?: string; canVoid: boolean;
}
export interface AttendanceSummary {
  activityId: string; activityTitle: string; sessions: AttendanceSession[]; sessionCount: number; totalAttendance: number; averageAttendance: number;
  firstTimers: number; canRecord: boolean; canViewIndividual: boolean;
}
export interface RecordForm { userId?: string | null; participantName?: string | null; category: AttendeeCategory; firstTime: boolean; present: boolean; }
export interface SessionForm {
  sessionDate: string; title: string | null; aggregateCount: number | null; visitorCount: number; firstTimerCount: number; volunteerCount: number;
  notes: string | null; records: RecordForm[];
}
export interface NamedRecord { id: string; userId?: string; name: string; category: AttendeeCategory; firstTime: boolean; present: boolean; }
export interface Engagement {
  interested: boolean; interestCount?: number; canRegisterInterest: boolean; canGiveFeedback: boolean; mine?: { rating: number; comments?: string };
  feedbackCount?: number; averageRating?: number; distribution?: number[]; comments?: string[];
}
export interface Participation {
  ministryId: string; ministryName: string; sessions: number; totalAttendance: number; averageAttendance: number; firstTimers: number; averageRating?: number;
  months: { month: string; sessions: number; attendance: number; firstTimers: number }[]; members: { userId: string; name: string; sessionsAttended: number }[];
  canViewIndividual: boolean;
}

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class AttendanceApi {
  private readonly http = inject(HttpClient);

  summary(activityId: string): Observable<AttendanceSummary> { return this.http.get<ApiResponse<AttendanceSummary>>(`/api/v1/activities/${activityId}/attendance`).pipe(unwrap()); }
  record(activityId: string, body: SessionForm): Observable<AttendanceSession> {
    return this.http.post<ApiResponse<AttendanceSession>>(`/api/v1/activities/${activityId}/attendance-sessions`, body).pipe(unwrap());
  }
  named(sessionId: string): Observable<NamedRecord[]> { return this.http.get<ApiResponse<NamedRecord[]>>(`/api/v1/attendance-sessions/${sessionId}/records`).pipe(unwrap()); }
  voidSession(sessionId: string, reason: string): Observable<AttendanceSession> {
    return this.http.post<ApiResponse<AttendanceSession>>(`/api/v1/attendance-sessions/${sessionId}/void`, { reason }).pipe(unwrap());
  }
  engagement(activityId: string): Observable<Engagement> { return this.http.get<ApiResponse<Engagement>>(`/api/v1/activities/${activityId}/engagement`).pipe(unwrap()); }
  feedback(activityId: string, rating: number, comments: string | null): Observable<Engagement> {
    return this.http.put<ApiResponse<Engagement>>(`/api/v1/activities/${activityId}/feedback`, { rating, comments }).pipe(unwrap());
  }
  setInterest(activityId: string, interested: boolean): Observable<Engagement> {
    const url = `/api/v1/activities/${activityId}/interest`;
    return (interested ? this.http.put<ApiResponse<Engagement>>(url, {}) : this.http.delete<ApiResponse<Engagement>>(url)).pipe(unwrap());
  }
  participation(ministryId: string): Observable<Participation> { return this.http.get<ApiResponse<Participation>>(`/api/v1/ministries/${ministryId}/participation`).pipe(unwrap()); }
}
