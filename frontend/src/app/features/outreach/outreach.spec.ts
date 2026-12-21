import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of, throwError } from 'rxjs';
import { MinistryOutreach } from './ministry-outreach';
import { OutreachApi, OutreachRecord, Summary } from './outreach.api';

describe('OutreachApi', () => {
  it('posts aggregate figures and voids with a reason', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const api = TestBed.inject(OutreachApi);
    const http = TestBed.inject(HttpTestingController);
    api.voidRecord('r1', 'Entered twice').subscribe();
    const req = http.expectOne('/api/v1/outreach/r1/void');
    expect(req.request.body).toEqual({ reason: 'Entered twice' });
    req.flush({ success: true, data: {}, timestamp: '' });
    api.churchSummary('2026-01-01').subscribe();
    const s = http.expectOne(r => r.url === '/api/v1/outreach/summary');
    expect(s.request.params.get('from')).toBe('2026-01-01');
    expect(s.request.params.has('to')).toBe(false);
    s.flush({ success: true, data: { totals: [], byMinistry: [] }, timestamp: '' });
    http.verify();
  });
});

const record = (over: Partial<OutreachRecord> = {}): OutreachRecord => ({
  id: 'r1', ministryId: 'm1', type: 'OUTREACH', indicator: 'PEOPLE_REACHED', indicatorLabel: 'People reached', periodStart: '2026-12-01', periodEnd: '2026-12-07', quantity: 100,
  narrativeHidden: false, confidential: false, submittedBy: { id: 'u1', name: 'Lea' }, createdAt: '2026-12-08T10:00:00Z', voided: false, canVoid: false, ...over,
});
const summary: Summary = { totals: [{ type: 'OUTREACH', indicator: 'PEOPLE_REACHED', label: 'People reached', quantity: 100, records: 1 }], byMinistry: [] };

function render(api: Partial<OutreachApi>, canSubmit: boolean): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers: [{ provide: OutreachApi, useValue: api }, { provide: MatDialog, useValue: { open: vi.fn() } }] });
  const f = TestBed.createComponent(MinistryOutreach);
  f.componentRef.setInput('ministryId', 'm1');
  f.componentRef.setInput('canSubmit', canSubmit);
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}
const labels = (el: HTMLElement) => [...el.querySelectorAll('button')].map(b => b.textContent!.trim());

describe('MinistryOutreach', () => {
  const ok = { ministrySummary: () => of(summary), list: () => of({ items: [record({ canVoid: true })], page: 0, size: 20, totalItems: 1, totalPages: 1 }) };

  it('shows totals and offers recording only to the submitting leader', () => {
    const el = render(ok, true);
    expect(el.textContent).toContain('People reached');
    expect(labels(el)).toEqual(['Record impact', 'Void']);
    expect(labels(render(ok, false))).toEqual(['Void']);
  });

  it('notes a hidden confidential narrative without showing it', () => {
    const el = render({ ...ok, list: () => of({ items: [record({ confidential: true, narrativeHidden: true })], page: 0, size: 20, totalItems: 1, totalPages: 1 }) }, false);
    expect(el.textContent).toContain('A confidential narrative is attached.');
  });

  it('renders nothing when the server refuses access', () => {
    const el = render({ ministrySummary: () => throwError(() => ({ code: 'ACCESS_DENIED' })), list: () => throwError(() => ({})) }, false);
    expect(el.textContent!.trim()).toBe('');
  });
});
