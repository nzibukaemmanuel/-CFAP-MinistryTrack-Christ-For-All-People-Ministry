import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, map, tap } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';

export interface AppNotification { id: string; type: string; title: string; message?: string; entityType?: string; entityId?: string; read: boolean; createdAt: string; }

export interface NotificationPreferences { emailEnabled: boolean; emailAvailable: boolean; }

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

/** In-app notifications for the signed-in user. Keeps a shared unread counter for the header bell. */
@Injectable({ providedIn: 'root' })
export class NotificationsApi {
  private readonly http = inject(HttpClient);
  readonly unread = signal(0);

  list(page: number, size: number, unreadOnly: boolean): Observable<PageResponse<AppNotification>> {
    const params = new HttpParams().set('page', page).set('size', size).set('unreadOnly', unreadOnly);
    return this.http.get<ApiResponse<PageResponse<AppNotification>>>('/api/v1/notifications', { params }).pipe(unwrap());
  }
  refreshCount(): void {
    this.http.get<ApiResponse<{ count: number }>>('/api/v1/notifications/unread-count').pipe(unwrap()).subscribe({ next: c => this.unread.set(c.count), error: () => undefined });
  }
  preferences(): Observable<NotificationPreferences> { return this.http.get<ApiResponse<NotificationPreferences>>('/api/v1/notifications/preferences').pipe(unwrap()); }
  setEmail(emailEnabled: boolean): Observable<NotificationPreferences> {
    return this.http.put<ApiResponse<NotificationPreferences>>('/api/v1/notifications/preferences', { emailEnabled }).pipe(unwrap());
  }
  markRead(id: string): Observable<AppNotification> {
    return this.http.post<ApiResponse<AppNotification>>(`/api/v1/notifications/${id}/read`, {}).pipe(unwrap(), tap(() => this.refreshCount()));
  }
  markAllRead(): Observable<{ updated: number }> {
    return this.http.post<ApiResponse<{ updated: number }>>('/api/v1/notifications/read-all', {}).pipe(unwrap(), tap(() => this.unread.set(0)));
  }
}

/** Where a notification leads. */
export function notificationLink(n: AppNotification): string[] | null {
  switch (n.entityType) {
    case 'ACTIVITY': return ['/activities', n.entityId ?? ''];
    case 'REPORT': return ['/reports', n.entityId ?? ''];
    case 'BUDGET': return ['/budgets'];
    case 'CARE_ITEM': return ['/care'];
    case 'PRAYER_REQUEST': return ['/prayer'];
    case 'USER': return n.type === 'REGISTRATION_REQUEST' ? ['/users'] : null;
    case 'MINISTRY': return n.type.startsWith('JOIN_') ? ['/membership'] : ['/ministries', n.entityId ?? ''];
    case 'PORTAL_POST':
      if (['PORTAL_PROPOSAL', 'PORTAL_RETURNED', 'PORTAL_PUBLISHED'].includes(n.type)) return ['/portal-admin'];
      return n.type === 'PORTAL_EVENT' ? ['/events'] : n.type === 'PORTAL_LIVE' ? ['/gallery'] : ['/news'];
    default: return null;
  }
}
