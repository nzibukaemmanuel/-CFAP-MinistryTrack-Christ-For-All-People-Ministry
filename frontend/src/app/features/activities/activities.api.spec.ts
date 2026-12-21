import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivitiesApi } from './activities.api';

describe('ActivitiesApi', () => {
  let api: ActivitiesApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(ActivitiesApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('sends only the filters that are set', () => {
    api.list({ status: 'SUBMITTED', mine: false, page: 0, size: 15 }).subscribe();
    const req = http.expectOne(r => r.url === '/api/v1/activities');
    expect(req.request.params.get('status')).toBe('SUBMITTED');
    expect(req.request.params.has('mine')).toBe(false);
    expect(req.request.params.has('q')).toBe(false);
    req.flush({ success: true, data: { items: [], page: 0, size: 15, totalItems: 0, totalPages: 0 }, timestamp: '' });
  });

  it('posts workflow transitions with the reason', () => {
    api.transition('a1', 'DELAY', 'Rain').subscribe();
    const req = http.expectOne('/api/v1/activities/a1/transitions');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ action: 'DELAY', reason: 'Rain' });
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('posts approval decisions', () => {
    api.decide('a1', 'REVISION_REQUESTED', 'Add budget').subscribe();
    const req = http.expectOne('/api/v1/activities/a1/decision');
    expect(req.request.body).toEqual({ decision: 'REVISION_REQUESTED', comments: 'Add budget' });
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('requests the calendar range as ISO instants', () => {
    const from = new Date('2030-01-01T00:00:00Z'), to = new Date('2030-02-01T00:00:00Z');
    api.calendar(from, to, 'm1').subscribe(e => expect(e).toEqual([]));
    const req = http.expectOne(r => r.url === '/api/v1/activities/calendar');
    expect(req.request.params.get('from')).toBe(from.toISOString());
    expect(req.request.params.get('ministryId')).toBe('m1');
    req.flush({ success: true, data: [], timestamp: '' });
  });

  it('removes an assignment with DELETE', () => {
    api.unassign('a1', 'x1').subscribe();
    const req = http.expectOne('/api/v1/activities/a1/assignments/x1');
    expect(req.request.method).toBe('DELETE');
    req.flush({ success: true, data: {}, timestamp: '' });
  });
});
