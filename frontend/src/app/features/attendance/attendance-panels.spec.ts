import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of, throwError } from 'rxjs';
import { ActivityAttendancePanel } from './activity-attendance';
import { ActivityEngagementPanel } from './activity-engagement';
import { AttendanceApi, AttendanceSummary, Engagement } from './attendance.api';

const person = { id: 'u1', name: 'Cora Coordinator' };

function summary(over: Partial<AttendanceSummary> = {}): AttendanceSummary {
  return {
    activityId: 'a1', activityTitle: 'Service', sessionCount: 1, totalAttendance: 40, averageAttendance: 40, firstTimers: 3, canRecord: false, canViewIndividual: false,
    sessions: [{ id: 's1', sessionDate: '2026-12-01', total: 40, namedPresent: 0, visitors: 5, firstTimers: 3, volunteers: 2, recordedBy: person, createdAt: '2026-12-01T10:00:00Z', voided: false, canVoid: false }],
    ...over,
  };
}

function renderAttendance(api: Partial<AttendanceApi>): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers: [{ provide: AttendanceApi, useValue: api }, { provide: MatDialog, useValue: { open: vi.fn() } }] });
  const f = TestBed.createComponent(ActivityAttendancePanel);
  f.componentRef.setInput('activityId', 'a1');
  f.componentRef.setInput('ministryId', 'm1');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

const labels = (el: HTMLElement) => [...el.querySelectorAll('button:not([aria-haspopup=menu])')].map(b => b.textContent!.trim()).filter(t => t !== 'Previous' && t !== 'Next');
const menus = (el: HTMLElement) => el.querySelectorAll('button[aria-haspopup=menu]').length;

describe('ActivityAttendancePanel', () => {
  it('shows figures and only the actions the server allows', () => {
    const el = renderAttendance({ summary: () => of(summary()) });
    expect(el.textContent).toContain('Total attendance');
    expect(labels(el)).toEqual([]);
    expect(menus(el)).toBe(0);
  });

  it('offers recording, names and void when permitted', () => {
    const s = summary({ canRecord: true, canViewIndividual: true });
    s.sessions[0].canVoid = true;
    const el = renderAttendance({ summary: () => of(s) });
    expect(labels(el)).toEqual(['Record attendance']);
    expect(menus(el)).toBe(1); // names and void live in the row's kebab menu
  });

  it('renders nothing when the server refuses access', () => {
    const el = renderAttendance({ summary: () => throwError(() => ({ code: 'ACCESS_DENIED' })) });
    expect(el.textContent!.trim()).toBe('');
  });
});

function renderEngagement(e: Engagement): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers: [{ provide: AttendanceApi, useValue: { engagement: () => of(e) } }, { provide: MatDialog, useValue: { open: vi.fn() } }] });
  const f = TestBed.createComponent(ActivityEngagementPanel);
  f.componentRef.setInput('activityId', 'a1');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

describe('ActivityEngagementPanel', () => {
  it('lets a member register interest but shows no statistics', () => {
    const el = renderEngagement({ interested: false, canRegisterInterest: true, canGiveFeedback: false });
    expect(labels(el)).toEqual(["I'm interested"]);
    expect(el.textContent).not.toContain('Feedback:');
  });

  it('offers feedback after completion and shows leader statistics', () => {
    const el = renderEngagement({ interested: false, canRegisterInterest: false, canGiveFeedback: true, feedbackCount: 2, averageRating: 4.5, comments: ['Great'] });
    expect(labels(el)).toEqual(['Give feedback']);
    expect(el.textContent).toContain('average 4.5');
    expect(el.textContent).toContain('Great');
  });

  it('renders nothing when there is nothing to do or show', () => {
    expect(renderEngagement({ interested: false, canRegisterInterest: false, canGiveFeedback: false }).textContent!.trim()).toBe('');
  });
});
