import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MinistriesApi, Ministry } from './ministries.api';
import { MinistryDetail } from './ministry-detail';

const base: Ministry = {
  id: 'm1', name: 'Choir', description: null, purpose: null, categoryId: null, categoryName: null,
  leader: null, establishedOn: null, status: 'ACTIVE', memberCount: 0, createdAt: '2026-01-01T00:00:00Z',
  canManage: false, canManageMembers: false,
};

function render(m: Ministry) {
  const api = {
    categories: () => of([]), get: () => of(m),
    members: () => of({ items: [], page: 0, size: 100, totalItems: 0, totalPages: 0 }),
  };
  TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: MinistriesApi, useValue: api }] });
  const f = TestBed.createComponent(MinistryDetail);
  f.componentRef.setInput('id', 'm1');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

describe('MinistryDetail', () => {
  it('shows no management controls to a plain member', () => {
    const el = render(base);
    expect(el.textContent).toContain('Choir');
    expect(el.textContent).not.toContain('Add member');
    expect(el.textContent).not.toContain('Deactivate');
    expect(el.textContent).not.toContain('Contact');
  });

  it('shows member and lifecycle controls to a manager', () => {
    const el = render({ ...base, canManage: true, canManageMembers: true });
    expect(el.textContent).toContain('Add member');
    expect(el.textContent).toContain('Deactivate');
    expect(el.textContent).toContain('Assign leader');
  });

  it('hides Add member on an inactive department', () => {
    const el = render({ ...base, status: 'INACTIVE', canManage: true, canManageMembers: true });
    expect(el.textContent).not.toContain('Add member');
    expect(el.textContent).toContain('inactive');
  });
});
