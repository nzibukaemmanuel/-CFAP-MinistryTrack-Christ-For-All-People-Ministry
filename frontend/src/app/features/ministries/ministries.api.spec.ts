import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MinistriesApi } from './ministries.api';

describe('MinistriesApi', () => {
  let api: MinistriesApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(MinistriesApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('lists with only the filters that are set', () => {
    let items = -1;
    api.list({ q: 'youth', page: 1, size: 12 }).subscribe(p => (items = p.items.length));
    const req = http.expectOne(r => r.url === '/api/v1/ministries');
    expect(req.request.params.get('q')).toBe('youth');
    expect(req.request.params.has('status')).toBe(false);
    expect(req.request.params.get('page')).toBe('1');
    req.flush({ success: true, data: { items: [], page: 1, size: 12, totalItems: 0, totalPages: 0 }, timestamp: '' });
    expect(items).toBe(0);
  });

  it('assigns a leader with PUT and unwraps the envelope', () => {
    let name = '';
    api.setLeader('m1', 'u1').subscribe(m => (name = m.name));
    const req = http.expectOne('/api/v1/ministries/m1/leader');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ leaderId: 'u1' });
    req.flush({ success: true, data: { name: 'Choir' }, timestamp: '' });
    expect(name).toBe('Choir');
  });

  it('removes a member with DELETE', () => {
    api.removeMember('m1', 'u1').subscribe();
    const req = http.expectOne('/api/v1/ministries/m1/members/u1');
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });

  it('requests former members explicitly', () => {
    api.members('m1', true).subscribe();
    const req = http.expectOne(r => r.url === '/api/v1/ministries/m1/members');
    expect(req.request.params.get('includeFormer')).toBe('true');
    req.flush({ success: true, data: { items: [], page: 0, size: 100, totalItems: 0, totalPages: 0 }, timestamp: '' });
  });
});
