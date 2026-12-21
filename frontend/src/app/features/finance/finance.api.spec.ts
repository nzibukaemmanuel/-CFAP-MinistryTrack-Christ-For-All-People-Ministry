import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FinanceApi } from './finance.api';

describe('FinanceApi', () => {
  let api: FinanceApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(FinanceApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('filters the budget queue by status', () => {
    api.budgets({ status: 'SUBMITTED', page: 1, size: 15 }).subscribe();
    const req = http.expectOne(r => r.url === '/api/v1/budgets');
    expect(req.request.params.get('status')).toBe('SUBMITTED');
    expect(req.request.params.get('page')).toBe('1');
    req.flush({ success: true, data: { items: [], page: 1, size: 15, totalItems: 0, totalPages: 0 }, timestamp: '' });
  });

  it('posts a budget decision with the approved amount', () => {
    api.decide('b1', 'APPROVE', 8000, 'Trimmed').subscribe();
    const req = http.expectOne('/api/v1/budgets/b1/decision');
    expect(req.request.body).toEqual({ outcome: 'APPROVE', approvedAmount: 8000, comments: 'Trimmed' });
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('records spending against the activity', () => {
    const body = { categoryId: 'c1', amount: 50, spentOn: '2026-12-01', description: 'Lunch', paymentReference: null, overspendExplanation: null };
    api.record('a1', body).subscribe();
    const req = http.expectOne('/api/v1/activities/a1/expenditures');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(body);
    req.flush({ success: true, data: {}, timestamp: '' });
  });

  it('voids spending with a reason', () => {
    api.voidExpenditure('e1', 'Duplicate').subscribe();
    const req = http.expectOne('/api/v1/expenditures/e1/void');
    expect(req.request.body).toEqual({ reason: 'Duplicate' });
    req.flush({ success: true, data: {}, timestamp: '' });
  });
});
