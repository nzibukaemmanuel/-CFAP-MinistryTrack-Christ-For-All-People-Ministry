import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AttendanceApi } from './attendance.api';

describe('AttendanceApi', () => {
  let api: AttendanceApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(AttendanceApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('posts a session to the activity', () => {
    const body = { sessionDate: '2026-12-01', title: null, aggregateCount: 40, visitorCount: 1, firstTimerCount: 0, volunteerCount: 0, notes: null, records: [] };
    api.record('a1', body).subscribe();
    const req = http.expectOne('/api/v1/activities/a1/attendance-sessions');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(body);
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('voids a session with a reason', () => {
    api.voidSession('s1', 'Counted twice').subscribe();
    const req = http.expectOne('/api/v1/attendance-sessions/s1/void');
    expect(req.request.body).toEqual({ reason: 'Counted twice' });
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('registers and withdraws interest with PUT and DELETE', () => {
    api.setInterest('a1', true).subscribe();
    http.expectOne(r => r.method === 'PUT' && r.url === '/api/v1/activities/a1/interest').flush({ success: true, data: {}, timestamp: '' });
    api.setInterest('a1', false).subscribe();
    http.expectOne(r => r.method === 'DELETE' && r.url === '/api/v1/activities/a1/interest').flush({ success: true, data: {}, timestamp: '' });
  });

  it('sends feedback as a rating with optional comments', () => {
    api.feedback('a1', 4, null).subscribe();
    const req = http.expectOne('/api/v1/activities/a1/feedback');
    expect(req.request.body).toEqual({ rating: 4, comments: null });
    req.flush({ success: true, data: {}, timestamp: '' });
  });
});
