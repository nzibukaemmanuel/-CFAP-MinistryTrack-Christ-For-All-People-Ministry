import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { Role, User } from '../../core/auth/auth.models';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export interface UserQuery { q?: string; enabled?: boolean | null; role?: string; page: number; size: number; }
export interface CreatedUser { user: User; temporaryPassword: string; }

@Injectable({ providedIn: 'root' })
export class UsersApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/v1/users';

  list(q: UserQuery): Observable<PageResponse<User>> {
    let params = new HttpParams().set('page', q.page).set('size', q.size);
    if (q.q) params = params.set('q', q.q);
    if (q.role) params = params.set('role', q.role);
    if (q.enabled !== null && q.enabled !== undefined) params = params.set('enabled', q.enabled);
    return this.http.get<ApiResponse<PageResponse<User>>>(this.base, { params }).pipe(map(r => r.data));
  }

  roles(): Observable<Role[]> {
    return this.http.get<ApiResponse<Role[]>>('/api/v1/roles').pipe(map(r => r.data));
  }

  create(body: { email: string; firstName: string; lastName: string; phone: string | null; roles: string[] }): Observable<CreatedUser> {
    return this.http.post<ApiResponse<CreatedUser>>(this.base, body).pipe(map(r => r.data));
  }

  update(id: string, body: { firstName: string; lastName: string; phone: string | null }): Observable<User> {
    return this.http.put<ApiResponse<User>>(`${this.base}/${id}`, body).pipe(map(r => r.data));
  }

  setRoles(id: string, roles: string[]): Observable<User> {
    return this.http.put<ApiResponse<User>>(`${this.base}/${id}/roles`, { roles }).pipe(map(r => r.data));
  }

  resetMfa(id: string): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/mfa/reset`, {});
  }

  setEnabled(id: string, enabled: boolean): Observable<User> {
    return this.http.patch<ApiResponse<User>>(`${this.base}/${id}/status`, { enabled }).pipe(map(r => r.data));
  }
}
