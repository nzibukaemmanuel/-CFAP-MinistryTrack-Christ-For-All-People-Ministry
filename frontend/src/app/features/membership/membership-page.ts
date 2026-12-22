import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { PageResponse } from '../../core/models/api.models';
import { ToastService } from '../../core/services/toast.service';
import { PAGE_SIZE, Pager, slicePage } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { ReasonDialog } from '../portal/reason-dialog';
import { DepartmentRow, IncomingRequest, MembershipApi, MyRequest } from './membership.api';

const STATUS: Record<MyRequest['status'], string> = { PENDING: 'Waiting', APPROVED: 'Approved', DECLINED: 'Declined', CANCELLED: 'Withdrawn' };

/** Self-service membership: browse departments, ask to join, follow your requests; leaders review requests here too. */
@Component({
  selector: 'app-membership-page',
  imports: [DatePipe, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-6">
      <div><h2 class="text-2xl font-bold">Join a department</h2><p class="text-sm text-muted">Find where you would like to serve. The department leader answers your request.</p></div>
      @if (error()) { <p role="alert" class="text-sm text-danger">{{ error() }}</p> }

      @if ((incoming()?.totalItems ?? 0) > 0) {
        <div class="card overflow-x-auto" aria-labelledby="inc-h">
          <h3 id="inc-h" class="border-b border-line p-4 font-semibold">Requests waiting for you</h3>
          <table class="w-full text-left text-sm">
            <thead><tr class="border-b border-line text-muted"><th class="p-3">Person</th><th class="p-3">Department</th><th class="p-3">Message</th><th class="p-3">Asked</th><th class="p-3"><span class="sr-only">Actions</span></th></tr></thead>
            <tbody>
              @for (r of incoming()?.items; track r.id) {
                <tr class="border-b border-line last:border-0">
                  <td class="p-3 font-medium">{{ r.person }}<div class="text-xs font-normal text-muted">{{ r.email }}</div></td>
                  <td class="p-3">{{ r.ministry }}</td><td class="p-3">{{ r.message || '—' }}</td>
                  <td class="p-3 whitespace-nowrap">{{ r.createdAt | date: 'mediumDate' }}</td>
                  <td class="p-3 text-right"><app-row-actions [items]="reviewActions(r)" [label]="'Actions for ' + r.person" /></td>
                </tr>
              }
            </tbody>
          </table>
          @if (incoming(); as p) { <div class="border-t border-line p-3"><app-pager [page]="p.page" [total]="p.totalItems" noun="request" (pageChange)="goIncoming($event)" /></div> }
        </div>
      }

      <div class="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        @for (d of departments(); track d.id) {
          <article class="card flex flex-col gap-2 p-4">
            <h3 class="font-semibold">{{ d.name }}</h3>
            @if (d.purpose) { <p class="text-sm">{{ d.purpose }}</p> }
            <p class="text-xs text-muted">@if (d.leader) { Led by {{ d.leader }} · } {{ d.memberCount }} {{ d.memberCount === 1 ? 'member' : 'members' }}</p>
            <div class="mt-auto pt-2">
              @switch (d.myStatus) {
                @case ('MEMBER') { <span class="badge">You are a member</span> }
                @case ('PENDING') { <span class="badge">Request sent, waiting for the leader</span> }
                @default { <button type="button" class="btn-primary" (click)="ask(d)">Request to join</button> }
              }
            </div>
          </article>
        } @empty { <p class="text-muted">No departments to show.</p> }
      </div>

      @if (mine().length > 0) {
        <div class="card overflow-x-auto" aria-labelledby="mine-h">
          <h3 id="mine-h" class="border-b border-line p-4 font-semibold">My requests</h3>
          <table class="w-full text-left text-sm">
            <thead><tr class="border-b border-line text-muted"><th class="p-3">Department</th><th class="p-3">Status</th><th class="p-3">Asked</th><th class="p-3">Answer</th><th class="p-3"><span class="sr-only">Actions</span></th></tr></thead>
            <tbody>
              @for (r of myRows(); track r.id) {
                <tr class="border-b border-line last:border-0">
                  <td class="p-3 font-medium">{{ r.ministry }}</td><td class="p-3"><span class="badge">{{ status(r.status) }}</span></td>
                  <td class="p-3 whitespace-nowrap">{{ r.createdAt | date: 'mediumDate' }}</td><td class="p-3">{{ r.decisionNote || '—' }}</td>
                  <td class="p-3 text-right"><app-row-actions [items]="myActions(r)" [label]="'Actions for your request to ' + r.ministry" /></td>
                </tr>
              }
            </tbody>
          </table>
          <div class="border-t border-line p-3"><app-pager [page]="minePage()" [total]="mine().length" noun="request" (pageChange)="minePage.set($event)" /></div>
        </div>
      }
    </section>`,
})
export class MembershipPage {
  private readonly api = inject(MembershipApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);

  protected readonly departments = signal<DepartmentRow[]>([]);
  protected readonly mine = signal<MyRequest[]>([]);
  protected readonly minePage = signal(0);
  protected readonly incoming = signal<PageResponse<IncomingRequest> | null>(null);
  protected readonly error = signal<string | null>(null);
  private incomingPage = 0;

  constructor() { this.load(); }

  protected status(s: MyRequest['status']): string { return STATUS[s]; }
  protected myRows(): MyRequest[] { return slicePage(this.mine(), this.minePage()); }
  protected goIncoming(p: number): void { this.incomingPage = p; this.loadIncoming(); }

  protected myActions(r: MyRequest): RowAction[] {
    return [{ label: 'Withdraw request', danger: true, hidden: r.status !== 'PENDING', run: () => this.api.cancel(r.id).subscribe({ next: () => { this.toast.success('Request withdrawn.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) }) }];
  }

  protected reviewActions(r: IncomingRequest): RowAction[] {
    return [
      { label: 'Approve', run: () => this.api.decide(r.id, 'APPROVE').subscribe({ next: () => { this.toast.success(`${r.person} is now a member.`); this.load(); }, error: e => this.toast.error(errorMessage(e)) }) },
      { label: 'Decline with a reason', danger: true, run: () => this.decline(r) },
    ];
  }

  protected ask(d: DepartmentRow): void {
    this.dialog.open(ReasonDialog, { data: { title: `Request to join ${d.name}`, label: 'A short message to the leader (optional)', confirm: 'Send request', required: false }, width: '440px', autoFocus: 'dialog' })
      .afterClosed().subscribe((msg: string | undefined) => {
        if (msg === undefined) return;
        this.api.request(d.id, msg).subscribe({ next: () => { this.toast.success('Request sent. The leader will answer soon.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
      });
  }

  private decline(r: IncomingRequest): void {
    this.dialog.open(ReasonDialog, { data: { title: `Decline ${r.person}`, label: 'Reason (the person will see it)', confirm: 'Decline' }, width: '440px', autoFocus: 'dialog' })
      .afterClosed().subscribe((note: string | undefined) => {
        if (note) this.api.decide(r.id, 'DECLINE', note).subscribe({ next: () => { this.toast.success('Request declined.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
      });
  }

  private load(): void {
    this.api.departments().subscribe({ next: d => this.departments.set(d), error: e => this.error.set(errorMessage(e)) });
    this.api.mine().subscribe({ next: m => this.mine.set(m), error: () => undefined });
    this.loadIncoming();
  }

  private loadIncoming(): void { this.api.incoming(this.incomingPage, PAGE_SIZE).subscribe({ next: p => this.incoming.set(p), error: () => undefined }); }
}
