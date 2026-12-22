import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, tap } from 'rxjs';
import { ApiResponse, PageResponse } from '../../core/models/api.models';
import { PersonRef } from '../ministries/ministries.api';

export type BudgetStatus = 'DRAFT' | 'SUBMITTED' | 'APPROVED' | 'REJECTED';

export interface ExpenseCategory { id: string; name: string; active: boolean; }
export interface Budget {
  id: string; activityId: string; activityTitle: string; ministryId: string; ministryName: string; requestedAmount: number; approvedAmount?: number;
  status: BudgetStatus; justification: string; decisionComments?: string; requestedBy: PersonRef; decidedBy?: PersonRef; decidedAt?: string; createdAt: string;
  can: { edit: boolean; submit: boolean; decide: boolean };
}
export interface Expenditure {
  id: string; budgetId: string; categoryId: string; categoryName: string; amount: number; spentOn: string; description: string; paymentReference?: string;
  overspendExplanation?: string; recordedBy: PersonRef; recordedAt: string; voided: boolean; voidedAt?: string; voidedBy?: PersonRef; voidReason?: string; canVoid: boolean;
  receiptName?: string; canAttachReceipt: boolean;
}
export interface ActivityFinance {
  currency: string; activityId: string; activityTitle: string; estimatedBudget?: number; budgets: Budget[]; approved: number; spent: number; remaining: number;
  overspent: boolean; expenditures: Expenditure[]; canRequestBudget: boolean; canRecordExpenditure: boolean;
}
export interface FinanceRow { activityId: string; activityTitle: string; activityStatus: string; approved: number; spent: number; remaining: number; overspent: boolean; }
export interface MinistryFinance { currency: string; ministryId: string; ministryName: string; approved: number; spent: number; remaining: number; activities: FinanceRow[]; }
export interface BudgetForm { requestedAmount: number; justification: string; }
export interface ExpenditureForm {
  categoryId: string; amount: number; spentOn: string; description: string; paymentReference: string | null; overspendExplanation: string | null;
}

const unwrap = <T>() => map((r: ApiResponse<T>) => r.data);

@Injectable({ providedIn: 'root' })
export class FinanceApi {
  private readonly http = inject(HttpClient);

  categories(): Observable<ExpenseCategory[]> { return this.http.get<ApiResponse<ExpenseCategory[]>>('/api/v1/expense-categories').pipe(unwrap()); }
  budgets(f: { status?: string; page: number; size: number }): Observable<PageResponse<Budget>> {
    let params = new HttpParams().set('page', f.page).set('size', f.size);
    if (f.status) params = params.set('status', f.status);
    return this.http.get<ApiResponse<PageResponse<Budget>>>('/api/v1/budgets', { params }).pipe(unwrap());
  }
  activity(id: string): Observable<ActivityFinance> { return this.http.get<ApiResponse<ActivityFinance>>(`/api/v1/activities/${id}/finance`).pipe(unwrap()); }
  ministry(id: string): Observable<MinistryFinance> { return this.http.get<ApiResponse<MinistryFinance>>(`/api/v1/ministries/${id}/finance`).pipe(unwrap()); }
  createBudget(activityId: string, body: BudgetForm): Observable<Budget> { return this.http.post<ApiResponse<Budget>>(`/api/v1/activities/${activityId}/budgets`, body).pipe(unwrap()); }
  updateBudget(id: string, body: BudgetForm): Observable<Budget> { return this.http.put<ApiResponse<Budget>>(`/api/v1/budgets/${id}`, body).pipe(unwrap()); }
  submitBudget(id: string): Observable<Budget> { return this.http.post<ApiResponse<Budget>>(`/api/v1/budgets/${id}/submit`, {}).pipe(unwrap()); }
  decide(id: string, outcome: 'APPROVE' | 'REJECT', approvedAmount: number | null, comments: string | null): Observable<Budget> {
    return this.http.post<ApiResponse<Budget>>(`/api/v1/budgets/${id}/decision`, { outcome, approvedAmount, comments }).pipe(unwrap());
  }
  attachReceipt(expenditureId: string, file: File): Observable<void> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.http.post<ApiResponse<void>>(`/api/v1/expenditures/${expenditureId}/receipt`, body).pipe(map(() => undefined));
  }
  downloadReceipt(e: Expenditure): Observable<Blob> {
    return this.http.get(`/api/v1/expenditures/${e.id}/receipt`, { responseType: 'blob' }).pipe(tap(blob => {
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url; link.download = e.receiptName ?? 'receipt'; link.rel = 'noopener';
      document.body.appendChild(link); link.click(); link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    }));
  }
  record(activityId: string, body: ExpenditureForm): Observable<Expenditure> { return this.http.post<ApiResponse<Expenditure>>(`/api/v1/activities/${activityId}/expenditures`, body).pipe(unwrap()); }
  voidExpenditure(id: string, reason: string): Observable<Expenditure> { return this.http.post<ApiResponse<Expenditure>>(`/api/v1/expenditures/${id}/void`, { reason }).pipe(unwrap()); }
}

export const BUDGET_STATUS_LABEL: Record<BudgetStatus, string> = { DRAFT: 'Draft', SUBMITTED: 'Awaiting decision', APPROVED: 'Approved', REJECTED: 'Rejected' };
export const BUDGET_STATUS_CLASS: Record<BudgetStatus, string> = {
  DRAFT: 'bg-muted/20 text-muted', SUBMITTED: 'bg-warning/15 text-warning', APPROVED: 'bg-success/15 text-success', REJECTED: 'bg-danger/10 text-danger',
};
