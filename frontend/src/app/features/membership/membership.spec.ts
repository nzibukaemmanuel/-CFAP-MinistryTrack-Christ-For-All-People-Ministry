import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MembershipPage } from './membership-page';

const ok = (data: unknown) => ({ success: true, data, timestamp: '' });

describe('MembershipPage', () => {
  function render(incomingTotal: number) {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const f = TestBed.createComponent(MembershipPage);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/membership/departments').flush(ok([
      { id: 'a', name: 'Choir', purpose: 'Praise', leader: 'Joy', memberCount: 4, myStatus: null },
      { id: 'b', name: 'Ushers', memberCount: 1, myStatus: 'PENDING' },
      { id: 'c', name: 'Youth', memberCount: 1, myStatus: 'MEMBER' },
    ]));
    http.expectOne('/api/v1/membership/requests/mine').flush(ok([]));
    http.expectOne(r => r.url === '/api/v1/membership/requests/incoming').flush(ok({
      items: incomingTotal ? [{ id: 'r1', ministryId: 'a', ministry: 'Choir', person: 'Ann Uwase', email: 'ann@example.org', createdAt: '2026-12-01T10:00:00Z' }] : [],
      page: 0, size: 10, totalItems: incomingTotal, totalPages: 1 }));
    f.detectChanges();
    return f.nativeElement as HTMLElement;
  }

  it('offers to join only departments the person is not in or waiting for', () => {
    const el = render(0);
    expect(el.querySelectorAll('button.btn-primary').length).toBe(1);
    expect(el.textContent).toContain('Request sent, waiting for the leader');
    expect(el.textContent).toContain('You are a member');
    expect(el.textContent).not.toContain('Requests waiting for you');
  });

  it('shows leaders the requests waiting for them', () => {
    const el = render(1);
    expect(el.textContent).toContain('Requests waiting for you');
    expect(el.textContent).toContain('Ann Uwase');
    expect(el.querySelectorAll('button[aria-haspopup=menu]').length).toBe(1);
  });
});
