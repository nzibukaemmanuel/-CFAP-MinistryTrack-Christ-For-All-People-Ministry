import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';

export interface Upcoming { id: string; title: string; ministryName: string; startAt: string; status: string; }
export interface AttentionItem { key: string; label: string; count: number; link: string; }
export interface PortalStats { publishedLast30Days: number; upcomingEvents: number; liveNow: number; awaitingReview: number; }
export interface SecurityHealth {
  activeAccounts: number; twoStepAccounts: number; twoStepRequired: boolean; failedSignIns7Days: number; lockedAccounts: number; demoAccountsActive: number; neverSignedIn: number;
}
export interface Change { current: number; previous: number; }
export interface Trends { activitiesCompleted: Change; attendance: Change; }
export interface DepartmentActivity { id: string; name: string; activitiesLast90Days: number; lastActivityAt?: string | null; }
export interface Dashboard {
  scope: 'CHURCH' | 'MINISTRY' | 'PERSONAL'; ministries?: number; activitiesByStatus?: Record<string, number>; upcoming: Upcoming[];
  pending?: { activitiesToApprove?: number; reportsToReview?: number; budgetsToDecide?: number };
  finance?: { approved: number; spent: number; remaining: number }; attendanceTrend?: { month: string; attendance: number }[]; activeUsers?: number; currency: string;
  attention?: AttentionItem[]; portal?: PortalStats; security?: SecurityHealth; trends?: Trends; departments?: DepartmentActivity[];
}

@Injectable({ providedIn: 'root' })
export class DashboardApi {
  private readonly http = inject(HttpClient);
  get(): Observable<Dashboard> { return this.http.get<ApiResponse<Dashboard>>('/api/v1/dashboard').pipe(map(r => r.data)); }
}
