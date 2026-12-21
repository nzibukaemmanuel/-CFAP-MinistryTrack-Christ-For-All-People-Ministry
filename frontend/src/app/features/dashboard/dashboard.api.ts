import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';

export interface Upcoming { id: string; title: string; ministryName: string; startAt: string; status: string; }
export interface Dashboard {
  scope: 'CHURCH' | 'MINISTRY' | 'PERSONAL'; ministries?: number; activitiesByStatus?: Record<string, number>; upcoming: Upcoming[];
  pending?: { activitiesToApprove?: number; reportsToReview?: number; budgetsToDecide?: number };
  finance?: { approved: number; spent: number; remaining: number }; attendanceTrend?: { month: string; attendance: number }[]; activeUsers?: number; currency: string;
}

@Injectable({ providedIn: 'root' })
export class DashboardApi {
  private readonly http = inject(HttpClient);
  get(): Observable<Dashboard> { return this.http.get<ApiResponse<Dashboard>>('/api/v1/dashboard').pipe(map(r => r.data)); }
}
