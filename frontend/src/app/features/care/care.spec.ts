import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialogModule } from '@angular/material/dialog';
import { CareItem } from './care.api';
import { CarePage } from './care-page';

const ok = (data: unknown) => ({ success: true, data, timestamp: '' });
const item = (over: Partial<CareItem> = {}): CareItem => ({ id: 'c1', kind: 'VISITOR_FOLLOWUP', personName: 'Visitor Vera', summary: 'Came on Sunday', ownerId: 'u1', ownerName: 'Pastor Jean',
  dueOn: '2026-12-01', status: 'OPEN', createdAt: '2026-11-30T10:00:00Z', overdue: true, notes: [], ...over });

describe('CarePage', () => {
  it('lists the items assigned to me first and flags overdue ones', async () => {
    TestBed.configureTestingModule({ imports: [MatDialogModule], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(CarePage);
    f.detectChanges();
    await Promise.resolve();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/care/owners').flush(ok([{ id: 'u1', name: 'Pastor Jean' }]));
    const req = http.expectOne(r => r.url === '/api/v1/care');
    expect(req.request.params.get('view')).toBe('mine');
    req.flush(ok({ items: [item()], page: 0, size: 10, totalItems: 1, totalPages: 1 }));
    f.detectChanges();
    const text = (f.nativeElement as HTMLElement).textContent!;
    expect(text).toContain('Visitor Vera');
    expect(text).toContain('Overdue');
    expect(text).toContain('Visitor follow-up');
  });
});
