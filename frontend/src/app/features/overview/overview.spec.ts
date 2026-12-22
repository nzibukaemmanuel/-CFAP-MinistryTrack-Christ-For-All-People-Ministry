import { Component, input } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { SystemStatusService } from '../../core/services/system-status.service';
import { Chart } from '../../shared/components/chart/chart';
import { Dashboard, DashboardApi } from '../dashboard/dashboard.api';
import { Overview, describeChange } from './overview';

@Component({ selector: 'app-chart', template: '<div class="chart-stub"></div>' })
class ChartStub { readonly option = input<unknown>(); readonly label = input<string>(); }

function render(d: Dashboard): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({
    providers: [provideRouter([]), { provide: DashboardApi, useValue: { get: () => of(d) } }, { provide: AuthService, useValue: { user: signal({ firstName: 'Ada' }) } }, { provide: SystemStatusService, useValue: { apiStatus: () => of('UP') } },
      { provide: BrandingService, useValue: { appName: () => 'App', churchName: () => 'Church' } }],
  }).overrideComponent(Overview, { remove: { imports: [Chart] }, add: { imports: [ChartStub] } });
  const f = TestBed.createComponent(Overview);
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

describe('Overview dashboard', () => {
  it('shows church-wide queues, finance and charts for church leadership', () => {
    const el = render({ scope: 'CHURCH', ministries: 12, activitiesByStatus: { APPROVED: 3 }, upcoming: [], currency: 'RWF',
      pending: { activitiesToApprove: 2, reportsToReview: 1, budgetsToDecide: 4 }, finance: { approved: 1000, spent: 400, remaining: 600 },
      attendanceTrend: [{ month: '2026-12', attendance: 50 }] });
    expect(el.textContent).toContain('Active departments');
    expect(el.textContent).toContain('Activities awaiting approval');
    expect(el.textContent).toContain('Budgets awaiting a decision');
    expect(el.textContent).toContain('600');
    expect(el.querySelectorAll('.chart-stub').length).toBe(2);
  });

  it('shows no finance, queues or charts to a plain member', () => {
    const el = render({ scope: 'PERSONAL', upcoming: [{ id: 'a1', title: 'Camp', ministryName: 'Youth', startAt: '2026-12-30T10:00:00Z', status: 'APPROVED' }], currency: 'RWF' });
    expect(el.textContent).toContain('Your upcoming activities');
    expect(el.textContent).toContain('Camp');
    expect(el.textContent).not.toContain('Approved budget');
    expect(el.textContent).not.toContain('awaiting');
    expect(el.querySelectorAll('.chart-stub').length).toBe(0);
  });

  it('shows system figures to the administrator without finance', () => {
    const el = render({ scope: 'PERSONAL', activeUsers: 7, upcoming: [], currency: 'RWF' });
    expect(el.textContent).toContain('Active users');
    expect(el.textContent).not.toContain('Approved budget');
  });

  it('puts what needs the person first, with a link to each item, and says so when nothing is waiting', () => {
    const el = render({ scope: 'CHURCH', upcoming: [], currency: 'RWF', attention: [
      { key: 'approve-activities', label: 'Activities waiting for your approval', count: 3, link: '/activities?status=SUBMITTED' },
      { key: 'notifications', label: 'Unread notifications', count: 5, link: '/notifications' }] });
    const links = Array.from(el.querySelectorAll('#attn-h ~ ul a')).map(a => a.getAttribute('href'));
    expect(links).toEqual(['/activities?status=SUBMITTED', '/notifications']);
    expect(el.textContent).toContain('Good');
    expect(el.textContent).toContain('Ada');
    const clear = render({ scope: 'PERSONAL', upcoming: [], currency: 'RWF', attention: [] });
    expect(clear.textContent).toContain('all caught up');
  });

  it('shows this month against last month, department activity and who has gone quiet', () => {
    const el = render({ scope: 'CHURCH', upcoming: [], currency: 'RWF', trends: { activitiesCompleted: { current: 6, previous: 4 }, attendance: { current: 80, previous: 100 } },
      departments: [{ id: 'd1', name: 'Youth', activitiesLast90Days: 5, lastActivityAt: '2026-12-01T10:00:00Z' }, { id: 'd2', name: 'Choir', activitiesLast90Days: 0, lastActivityAt: null }] });
    expect(el.textContent).toContain('2 more than last month (+50%)');
    expect(el.textContent).toContain('20 fewer than last month (-20%)');
    expect(el.textContent).toContain('Most active departments');
    expect(el.textContent).toContain('Youth');
    const quiet = el.textContent?.slice(el.textContent.indexOf('Gone quiet')) ?? '';
    expect(quiet).toContain('Choir');
    expect(quiet).toContain('No activity yet');
  });

  it('shows account security to administrators, warning about demo accounts, and portal figures to portal managers', () => {
    const el = render({ scope: 'CHURCH', upcoming: [], currency: 'RWF',
      security: { activeAccounts: 10, twoStepAccounts: 4, twoStepRequired: false, failedSignIns7Days: 3, lockedAccounts: 1, demoAccountsActive: 6, neverSignedIn: 2 },
      portal: { publishedLast30Days: 8, upcomingEvents: 3, liveNow: 1, awaitingReview: 2 } });
    expect(el.textContent).toContain('Account security');
    expect(el.textContent).toContain('40%');
    expect(el.textContent).toContain('4 of 10');
    expect(el.textContent).toContain('Disable these before real members use the system.');
    expect(el.textContent).toContain('Optional for now');
    expect(el.textContent).toContain('Posts published, last 30 days');
    expect(el.textContent).toContain('Posts to review');
    // none of it for a plain member
    const m = render({ scope: 'PERSONAL', upcoming: [], currency: 'RWF' });
    expect(m.textContent).not.toContain('Account security');
    expect(m.textContent).not.toContain('Members portal');
  });

  it('describes changes in plain words', () => {
    expect(describeChange({ current: 3, previous: 3 }, 'x')?.tone).toBe('flat');
    expect(describeChange({ current: 0, previous: 0 }, 'attendance')?.text).toBe('No attendance this month or last');
    expect(describeChange({ current: 5, previous: 0 }, 'x')?.text).toBe('5 this month, none last month');
    expect(describeChange({ current: 1, previous: 4 }, 'x')).toMatchObject({ tone: 'bad', arrow: '▼' });
    expect(describeChange(undefined, 'x')).toBeNull();
  });
});
