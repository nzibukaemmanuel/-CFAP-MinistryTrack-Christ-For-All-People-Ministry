import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { ActivityFinancePanel } from './activity-finance';
import { ActivityFinance, FinanceApi } from './finance.api';

const person = { id: 'u1', name: 'Ann Leader' };

function finance(over: Partial<ActivityFinance> = {}): ActivityFinance {
  return {
    currency: 'RWF', activityId: 'a1', activityTitle: 'Outreach', budgets: [], approved: 0, spent: 0, remaining: 0, overspent: false, expenditures: [],
    canRequestBudget: false, canRecordExpenditure: false, ...over,
  };
}

function render(d: ActivityFinance): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers: [{ provide: FinanceApi, useValue: { activity: () => of(d) } }, { provide: MatDialog, useValue: { open: vi.fn() } }] });
  const f = TestBed.createComponent(ActivityFinancePanel);
  f.componentRef.setInput('activityId', 'a1');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

const labels = (el: HTMLElement) => [...el.querySelectorAll('button')].map(b => b.textContent!.trim());

describe('ActivityFinancePanel', () => {
  it('offers only the actions the server allows', () => {
    expect(labels(render(finance({ canRequestBudget: true })))).toEqual(['Request budget']);
    expect(labels(render(finance({ canRecordExpenditure: true })))).toEqual(['Record spending']);
    expect(labels(render(finance()))).toEqual([]);
  });

  it('shows budget, spending and remaining figures from the server', () => {
    const el = render(finance({ approved: 80000, spent: 50000, remaining: 30000 }));
    expect(el.textContent).toContain('80,000');
    expect(el.textContent).toContain('50,000');
    expect(el.textContent).toContain('30,000');
    expect(el.textContent).not.toContain('Over budget');
  });

  it('flags an overspend and shows voided entries with their reason', () => {
    const el = render(finance({
      approved: 1000, spent: 1500, remaining: -500, overspent: true,
      expenditures: [{ id: 'e1', budgetId: 'b1', categoryId: 'c1', categoryName: 'Transport', amount: 200, spentOn: '2026-12-01', description: 'Bus', recordedBy: person,
        recordedAt: '2026-12-01T10:00:00Z', voided: true, voidedBy: person, voidReason: 'Duplicate entry', canVoid: false, canAttachReceipt: false }],
    }));
    expect(el.textContent).toContain('Over budget');
    expect(el.textContent).toContain('Duplicate entry');
    expect(labels(el)).not.toContain('Void');
  });

  it('offers receipt upload only when allowed and a download link once attached', () => {
    const row = { id: 'e1', budgetId: 'b1', categoryId: 'c1', categoryName: 'Food', amount: 200, spentOn: '2026-12-01', description: 'Lunch', recordedBy: person,
      recordedAt: '2026-12-01T10:00:00Z', voided: false, canVoid: false };
    const withUpload = render(finance({ expenditures: [{ ...row, canAttachReceipt: true }] }));
    expect(withUpload.querySelector('input[type=file]')).not.toBeNull();
    TestBed.resetTestingModule();
    const attached = render(finance({ expenditures: [{ ...row, canAttachReceipt: false, receiptName: 'lunch.pdf' }] }));
    expect(attached.querySelector('input[type=file]')).toBeNull();
    expect(attached.textContent).toContain('Receipt: lunch.pdf');
  });

  it('shows a Decide button only when the budget says the caller may decide', () => {
    const b = { id: 'b1', activityId: 'a1', activityTitle: 'Outreach', ministryId: 'm1', ministryName: 'Evangelism', requestedAmount: 100, status: 'SUBMITTED' as const,
      justification: 'Food', requestedBy: person, createdAt: '2026-12-01T10:00:00Z', can: { edit: false, submit: false, decide: true } };
    expect(labels(render(finance({ budgets: [b] })))).toEqual(['Decide']);
  });
});
