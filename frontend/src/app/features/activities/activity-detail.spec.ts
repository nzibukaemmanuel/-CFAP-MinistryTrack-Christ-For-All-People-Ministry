import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { MinistriesApi } from '../ministries/ministries.api';
import { ReportsApi } from '../reports/reports.api';
import { ActivitiesApi, ActivityDetail, Capabilities } from './activities.api';
import { ActivityDetailPage } from './activity-detail';

const none: Capabilities = { edit: false, submit: false, decide: false, start: false, delay: false, resume: false, complete: false, cancel: false, updateProgress: false, manageAssignments: false, manageTasks: false };

function detail(over: Partial<ActivityDetail> = {}, can: Partial<Capabilities> = {}): ActivityDetail {
  return {
    summary: { id: 'a1', ministryId: 'm1', ministryName: 'Choir', title: 'Youth Camp', categoryName: 'Event', status: 'DRAFT', priority: 'MEDIUM',
      startAt: '2030-01-01T10:00:00Z', endAt: '2030-01-01T12:00:00Z', location: null, owner: { id: 'u1', name: 'Lea Der' }, progressPercent: 0, requiresApproval: true },
    categoryId: 'c1', description: null, expectedOutcomes: null, targetAudience: null, planLevel: 'MONTHLY', expectedAttendance: null, estimatedBudget: 0,
    requiredResources: null, statusReason: null, completionSummary: null, completedAt: null, cancellationReason: null, createdBy: { id: 'u1', name: 'Lea Der' },
    createdAt: '2029-12-01T00:00:00Z', can: { ...none, ...can }, assignments: [], tasks: [], history: [], approvals: [], conflicts: [], objectives: [], ...over,
  };
}

function render(d: ActivityDetail): HTMLElement {
  TestBed.configureTestingModule({ providers: [
    provideRouter([]),
    { provide: ActivitiesApi, useValue: { categories: () => of([]), get: () => of(d) } },
    { provide: MinistriesApi, useValue: { list: () => of({ items: [], page: 0, size: 100, totalItems: 0, totalPages: 0 }) } },
    { provide: ReportsApi, useValue: { forActivity: () => of([]) } },
    { provide: AuthService, useValue: { user: () => ({ id: 'u9' }), hasPermission: () => false } },
  ] });
  const f = TestBed.createComponent(ActivityDetailPage);
  f.componentRef.setInput('id', 'a1');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

describe('ActivityDetailPage', () => {
  it('shows only the actions the server says are allowed', () => {
    const el = render(detail());
    expect(el.textContent).toContain('Youth Camp');
    expect(el.querySelectorAll('[role="group"] button')).toHaveLength(0);
    for (const t of ['Assign', 'Add task']) expect(el.textContent).not.toContain(t);
  });

  it('shows planner actions on a draft', () => {
    const el = render(detail({}, { edit: true, submit: true, cancel: true, manageAssignments: true, manageTasks: true }));
    for (const t of ['Edit', 'Submit for approval', 'Cancel activity', 'Assign', 'Add task']) expect(el.textContent).toContain(t);
  });

  it('shows the approval buttons to a reviewer and the feedback to a planner', () => {
    const reviewer = render(detail({ summary: { ...detail().summary, status: 'SUBMITTED' } }, { decide: true }));
    for (const t of ['Approve', 'Request changes', 'Reject']) expect(reviewer.textContent).toContain(t);
    TestBed.resetTestingModule();
    const planner = render(detail({ statusReason: 'Add a budget' }));
    expect(planner.textContent).toContain('Reviewer feedback');
    expect(planner.textContent).toContain('Add a budget');
  });

  it('warns about schedule conflicts', () => {
    const el = render(detail({ conflicts: [{ activityId: 'x', title: 'Choir Practice', ministryName: 'Music', startAt: '2030-01-01T10:00:00Z', endAt: '2030-01-01T11:00:00Z', kind: 'LOCATION' }] }));
    expect(el.textContent).toContain('Schedule conflicts');
    expect(el.textContent).toContain('Same location');
    expect(el.textContent).toContain('Choir Practice');
  });

  it('lets an assignee move only their own task', () => {
    const mk = (assigneeId: string) => detail({ tasks: [{ id: 't1', title: 'Pack', description: null, assignee: { id: assigneeId, name: 'X' }, dueDate: null, status: 'TODO', completedAt: null }] });
    expect(render(mk('u9')).querySelector('select[aria-label="Status of Pack"]')).not.toBeNull();
    TestBed.resetTestingModule();
    expect(render(mk('u2')).querySelector('select[aria-label="Status of Pack"]')).toBeNull();
  });
});
