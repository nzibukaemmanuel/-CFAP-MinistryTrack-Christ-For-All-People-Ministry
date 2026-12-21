import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ObjectivesApi } from './objectives.api';

describe('ObjectivesApi', () => {
  let api: ObjectivesApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(ObjectivesApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lists with only the filters that are set', () => {
    api.list({ scope: 'CHURCH', page: 0, size: 20 }).subscribe();
    const req = http.expectOne(r => r.url === '/api/v1/objectives');
    expect(req.request.params.get('scope')).toBe('CHURCH');
    expect(req.request.params.has('q')).toBe(false);
    expect(req.request.params.has('status')).toBe(false);
    req.flush({ success: true, data: { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }, timestamp: '' });
  });

  it('records a correction by naming the measurement it replaces', () => {
    api.measure('o1', 'i1', { measuredOn: '2024-01-01', value: 5, rating: null, notes: null, supersedesId: 'm0' }).subscribe();
    const req = http.expectOne('/api/v1/objectives/o1/indicators/i1/measurements');
    expect(req.request.method).toBe('POST');
    expect(req.request.body.supersedesId).toBe('m0');
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('changes status with PATCH', () => {
    api.setStatus('o1', 'ACHIEVED').subscribe();
    const req = http.expectOne('/api/v1/objectives/o1/status');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ status: 'ACHIEVED' });
    req.flush({ success: true, data: {}, timestamp: '' });
  });
});
