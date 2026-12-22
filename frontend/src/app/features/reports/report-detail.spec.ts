import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ReportCapabilities, ReportDetail, ReportsApi } from './reports.api';
import { ReportDetailPage } from './report-detail';

const none: ReportCapabilities = { edit: false, submit: false, reviewAsMinistry: false, reviewAsChurch: false, newVersion: false };

function detail(status: ReportDetail['summary']['status'], can: Partial<ReportCapabilities> = {}, over: Partial<ReportDetail> = {}): ReportDetail {
  return {
    summary: { id: 'r1', activityId: 'a1', activityTitle: 'Outreach', ministryId: 'm1', ministryName: 'Evangelism', versionNo: 1, status, author: { id: 'u1', name: 'Ann Author' } },
    estimatedBudget: 1000, achievements: 'Reached people', can: { ...none, ...can }, reviews: [], versions: [{ id: 'r1', versionNo: 1, status }], ...over,
  };
}

function render(d: ReportDetail): HTMLElement {
  TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: ReportsApi, useValue: { get: () => of(d) } }, { provide: MatDialog, useValue: { open: vi.fn() } }] });
  const f = TestBed.createComponent(ReportDetailPage);
  f.componentRef.setInput('id', 'r1');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

const buttons = (el: HTMLElement) => [...el.querySelectorAll('[role="group"] button')].map(b => b.textContent!.trim());

describe('ReportDetailPage', () => {
  it('shows an editor and submit to the author of a draft', () => {
    const el = render(detail('DRAFT', { edit: true, submit: true }));
    expect(el.querySelector('form')).not.toBeNull();
    expect(buttons(el)).toEqual(['Submit for review']);
  });

  it('shows read-only content and no actions to a viewer without rights', () => {
    const el = render(detail('APPROVED'));
    expect(el.querySelector('form')).toBeNull();
    expect(buttons(el)).toEqual([]);
    expect(el.textContent).toContain('Reached people');
  });

  it('offers the department reviewer forward and return, but not approve', () => {
    const b = buttons(render(detail('SUBMITTED', { reviewAsMinistry: true })));
    expect(b).toContain('Forward to church');
    expect(b).toContain('Return for revision');
    expect(b).not.toContain('Approve');
  });

  it('offers the church reviewer approve and return', () => {
    const b = buttons(render(detail('UNDER_REVIEW', { reviewAsChurch: true })));
    expect(b).toContain('Approve');
    expect(b).not.toContain('Forward to church');
  });

  it('shows the reviewer feedback when a report was returned', () => {
    const el = render(detail('RETURNED_FOR_REVISION', {}, { reviews: [{ id: 'v1', level: 'MINISTRY', decision: 'RETURNED_FOR_REVISION', comments: 'Add the budget', reviewer: { id: 'u2', name: 'Lea Der' }, at: '2030-01-01T00:00:00Z' }] }));
    expect(el.textContent).toContain('Returned:');
    expect(el.textContent).toContain('Add the budget');
  });
});
