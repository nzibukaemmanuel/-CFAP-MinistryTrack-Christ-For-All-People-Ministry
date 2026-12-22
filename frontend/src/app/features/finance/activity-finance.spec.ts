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

const labels = (el: HTMLElement) => [...el.querySelectorAll('button:not([aria-haspopup=menu])')].map(b => b.textContent!.trim()).filter(t => t !== 'Previous' && t !== 'Next');
const menus = (el: HTMLElement) => el.querySelectorAll('button[aria-haspopup=menu]').length;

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
    expect(menus(el)).toBe(0); // nothing may be done to a voided entry
  });

  it('offers receipt actions in the row menu only when allowed', () => {
    const row = { id: 'e1', budgetId: 'b1', categoryId: 'c1', categoryName: 'Food', amount: 200, spentOn: '2026-12-01', description: 'Lunch', recordedBy: person,
      recordedAt: '2026-12-01T10:00:00Z', voided: false, canVoid: false };
    expect(menus(render(finance({ expenditures: [{ ...row, canAttachReceipt: false }] })))).toBe(0);
    TestBed.resetTestingModule();
    expect(menus(render(finance({ expenditures: [{ ...row, canAttachReceipt: true }] })))).toBe(1); // Attach receipt
    TestBed.resetTestingModule();
    const attached = render(finance({ expenditures: [{ ...row, canAttachReceipt: false, receiptName: 'lunch.pdf' }] }));
    expect(menus(attached)).toBe(1); // View receipt
    expect(attached.textContent).toContain('Receipt: lunch.pdf');
  });

  it('shows the budget menu only when the budget allows an action', () => {
    const b = { id: 'b1', activityId: 'a1', activityTitle: 'Outreach', ministryId: 'm1', ministryName: 'Evangelism', requestedAmount: 100, status: 'SUBMITTED' as const,
      justification: 'Food', requestedBy: person, createdAt: '2026-12-01T10:00:00Z', can: { edit: false, submit: false, decide: true } };
    expect(menus(render(finance({ budgets: [b] })))).toBe(1);
    TestBed.resetTestingModule();
    expect(menus(render(finance({ budgets: [{ ...b, can: { edit: false, submit: false, decide: false } }] })))).toBe(0);
  });
});
