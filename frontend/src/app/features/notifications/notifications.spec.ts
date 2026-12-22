import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AppNotification, NotificationsApi, notificationLink } from './notifications.api';

describe('NotificationsApi', () => {
  let api: NotificationsApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(NotificationsApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('keeps a shared unread counter from the server', () => {
    api.refreshCount();
    http.expectOne('/api/v1/notifications/unread-count').flush({ success: true, data: { count: 3 }, timestamp: '' });
    expect(api.unread()).toBe(3);
  });

  it('resets the counter after marking everything read', () => {
    api.unread.set(5);
    api.markAllRead().subscribe();
    http.expectOne('/api/v1/notifications/read-all').flush({ success: true, data: { updated: 5 }, timestamp: '' });
    expect(api.unread()).toBe(0);
  });

  it('refreshes the counter after marking one read', () => {
    api.markRead('n1').subscribe();
    http.expectOne('/api/v1/notifications/n1/read').flush({ success: true, data: {}, timestamp: '' });
    http.expectOne('/api/v1/notifications/unread-count').flush({ success: true, data: { count: 1 }, timestamp: '' });
    expect(api.unread()).toBe(1);
  });

  it('reads and saves the email preference', () => {
    let result: unknown;
    api.setEmail(false).subscribe(r => (result = r));
    const req = http.expectOne('/api/v1/notifications/preferences');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ emailEnabled: false });
    req.flush({ success: true, data: { emailEnabled: false, emailAvailable: true }, timestamp: '' });
    expect(result).toEqual({ emailEnabled: false, emailAvailable: true });
  });

  it('links a notification to its record', () => {
    const n = (entityType: string): AppNotification => ({ id: 'n', type: 't', title: 'x', entityType, entityId: 'e1', read: false, createdAt: '' });
    expect(notificationLink(n('ACTIVITY'))).toEqual(['/activities', 'e1']);
    expect(notificationLink(n('REPORT'))).toEqual(['/reports', 'e1']);
    expect(notificationLink(n('BUDGET'))).toEqual(['/budgets']);
    expect(notificationLink(n('OTHER'))).toBeNull();
  });
});
