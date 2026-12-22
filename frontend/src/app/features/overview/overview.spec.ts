import { Component, input } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { BrandingService } from '../../core/services/branding.service';
import { SystemStatusService } from '../../core/services/system-status.service';
import { Chart } from '../../shared/components/chart/chart';
import { Dashboard, DashboardApi } from '../dashboard/dashboard.api';
import { Overview } from './overview';

@Component({ selector: 'app-chart', template: '<div class="chart-stub"></div>' })
class ChartStub { readonly option = input<unknown>(); readonly label = input<string>(); }

function render(d: Dashboard): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({
    providers: [provideRouter([]), { provide: DashboardApi, useValue: { get: () => of(d) } }, { provide: SystemStatusService, useValue: { apiStatus: () => of('UP') } },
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
});
