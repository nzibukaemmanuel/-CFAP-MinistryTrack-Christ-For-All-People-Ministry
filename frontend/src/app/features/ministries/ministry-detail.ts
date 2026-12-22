import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { Pager, slicePage } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { Category, Member, MemberRole, MinistriesApi, Ministry } from './ministries.api';
import { MinistryPerformance } from './ministry-performance';
import { MinistryFinancePanel } from '../finance/ministry-finance';
import { MinistryParticipation } from '../attendance/ministry-participation';
import { MinistryOutreach } from '../outreach/ministry-outreach';
import { ExportMenu } from '../exports/export-menu';
import { AddMemberDialog, AssignLeaderDialog, MinistryFormDialog } from './ministry-dialogs';

@Component({
  selector: 'app-ministry-detail',
  imports: [DatePipe, RouterLink, MinistryPerformance, MinistryFinancePanel, MinistryParticipation, MinistryOutreach, ExportMenu, Pager, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-5xl space-y-5">
      <a routerLink="/ministries" class="text-sm text-brand underline dark:text-white">&larr; All departments</a>

      @if (loading()) {
        <div class="skeleton h-40"></div><div class="skeleton h-64"></div>
      } @else if (error()) {
        <div class="card p-8 text-center" role="alert"><p class="text-danger">{{ error() }}</p>
          <a routerLink="/ministries" class="btn-ghost mt-4">Back to departments</a></div>
      } @else if (ministry(); as m) {
        <div class="card p-5">
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <div class="flex items-center gap-3">
                <h2 class="text-2xl font-bold">{{ m.name }}</h2>
                <span class="badge" [class]="m.status === 'ACTIVE' ? 'bg-success/15 text-success' : 'bg-muted/20 text-muted'">{{ m.status === 'ACTIVE' ? 'Active' : 'Inactive' }}</span>
              </div>
              @if (m.categoryName) { <p class="text-sm text-muted">{{ m.categoryName }}</p> }
            </div>
            <div class="flex flex-wrap gap-2">
              @if (m.canManageMembers) { <button type="button" class="btn-ghost" (click)="edit(m)">Edit</button> }
              @if (m.canManage) {
                <button type="button" class="btn-ghost" (click)="assignLeader(m)">{{ m.leader ? 'Change leader' : 'Assign leader' }}</button>
                <button type="button" class="btn-ghost" (click)="toggleActive(m)">{{ m.status === 'ACTIVE' ? 'Deactivate' : 'Activate' }}</button>
              }
            </div>
          </div>
          <dl class="mt-4 grid gap-4 text-sm sm:grid-cols-3">
            <div><dt class="text-muted">Leader</dt><dd class="font-medium">{{ m.leader?.name ?? 'Unassigned' }}</dd></div>
            <div><dt class="text-muted">Established</dt><dd class="font-medium">{{ m.establishedOn ? (m.establishedOn | date: 'mediumDate') : 'Not recorded' }}</dd></div>
            <div><dt class="text-muted">Active members</dt><dd class="font-medium">{{ m.memberCount }}</dd></div>
          </dl>
          <div class="mt-4 grid gap-4 text-sm md:grid-cols-2">
            <div><h3 class="font-semibold">Description</h3><p class="mt-1 whitespace-pre-line text-muted">{{ m.description || 'No description yet.' }}</p></div>
            <div><h3 class="font-semibold">Purpose</h3><p class="mt-1 whitespace-pre-line text-muted">{{ m.purpose || 'No purpose recorded.' }}</p></div>
          </div>
          @if (m.status === 'INACTIVE') {
            <p class="mt-4 rounded-lg bg-warning/10 p-3 text-sm text-warning">This department is inactive. Its history is preserved, but members cannot be added.</p>
          }
        </div>

        @if (m.canManageMembers || canViewAll) { <app-ministry-performance [ministryId]="m.id" /> }
        <div class="flex flex-wrap items-center justify-end gap-4">
          @if (canSeeFinance) { <app-export-menu dataset="finance" label="finance" [ministryId]="m.id" /> }
          @if (m.canManageMembers || canViewAll) { <app-export-menu dataset="participation" label="attendance" [ministryId]="m.id" /> }
          @if (canSeeOutreach) { <app-export-menu dataset="outreach" label="impact" [ministryId]="m.id" /> }
        </div>
        @if (canSeeFinance) { <app-ministry-finance [ministryId]="m.id" /> }
        @if (m.canManageMembers || canViewAll) { <app-ministry-participation [ministryId]="m.id" /> }
        @if (canSeeOutreach) { <app-ministry-outreach [ministryId]="m.id" [canSubmit]="canSubmitOutreach && m.leader?.id === myId()" /> }

        <div class="card">
          <div class="flex flex-wrap items-center justify-between gap-3 border-b border-line p-4">
            <h3 class="font-semibold">Members</h3>
            <div class="flex items-center gap-3">
              @if (m.canManageMembers) {
                <label class="flex items-center gap-2 text-sm"><input type="checkbox" [checked]="includeFormer()" (change)="toggleFormer()" /> Show former members</label>
                @if (m.status === 'ACTIVE') { <button type="button" class="btn-primary" (click)="addMember(m)">Add member</button> }
              }
            </div>
          </div>
          <div class="overflow-x-auto">
            <table class="w-full text-left text-sm">
              <caption class="sr-only">Department members</caption>
              <thead class="border-b border-line text-xs uppercase text-muted">
                <tr>
                  <th scope="col" class="p-3">Name</th><th scope="col" class="p-3">Role</th><th scope="col" class="p-3">Joined</th>
                  @if (m.canManageMembers) { <th scope="col" class="p-3">Contact</th><th scope="col" class="p-3 text-right">Actions</th> }
                </tr>
              </thead>
              <tbody>
                @if (membersLoading()) {
                  <tr><td colspan="5" class="p-3"><div class="skeleton h-6"></div></td></tr>
                } @else if (members().length === 0) {
                  <tr><td colspan="5" class="p-8 text-center text-muted">No members yet.</td></tr>
                } @else {
                  @for (p of memberRows(); track p.userId) {
                    <tr class="border-b border-line last:border-0" [class.opacity-60]="p.leftOn">
                      <td class="p-3 font-medium">{{ p.name }}</td>
                      <td class="p-3">
                        @if (m.canManageMembers && !p.leftOn && p.memberRole !== 'LEADER') {
                          <select class="input !w-auto !py-1" [value]="p.memberRole" (change)="setRole(m, p, $any($event.target).value)" [attr.aria-label]="'Role for ' + p.name">
                            <option value="MEMBER">Member</option><option value="COORDINATOR">Coordinator</option>
                          </select>
                        } @else { <span class="badge bg-brand/10 text-brand dark:text-white">{{ roleLabel(p.memberRole) }}</span> }
                      </td>
                      <td class="p-3 text-muted">{{ p.joinedOn | date: 'mediumDate' }}@if (p.leftOn) { &ndash; left {{ p.leftOn | date: 'mediumDate' }} }</td>
                      @if (m.canManageMembers) {
                        <td class="p-3 text-muted">{{ p.email }}@if (p.phone) {<br />{{ p.phone }}}</td>
                        <td class="p-3 text-right"><app-row-actions [items]="memberActions(m, p)" [label]="'Actions for ' + p.name" /></td>
                      }
                    </tr>
                  }
                }
              </tbody>
            </table>
          </div>
          <div class="border-t border-line p-3"><app-pager [page]="memberPage()" [total]="members().length" noun="member" (pageChange)="memberPage.set($event)" /></div>
        </div>
      }
    </section>`,
})
export class MinistryDetail {
  /** Route param, bound via withComponentInputBinding. */
  readonly id = input.required<string>();

  private readonly api = inject(MinistriesApi);
  private readonly dialog = inject(MatDialog);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  protected readonly ministry = signal<Ministry | null>(null);
  protected readonly members = signal<Member[]>([]);
  protected readonly memberPage = signal(0);
  protected memberRows(): Member[] { return slicePage(this.members(), this.memberPage()); }
  protected memberActions(m: Ministry, p: Member): RowAction[] {
    return [{ label: 'Remove from department', danger: true, hidden: !!p.leftOn || p.memberRole === 'LEADER', run: () => this.remove(m, p) }];
  }
  protected readonly loading = signal(true);
  protected readonly membersLoading = signal(true);
  protected readonly error = signal<string | null>(null);
  protected readonly includeFormer = signal(false);
  protected readonly canViewAll = inject(AuthService).hasPermission('MINISTRY_VIEW_ALL');
  protected readonly canSeeFinance = inject(AuthService).hasPermission('FINANCE_VIEW');
  protected readonly canSubmitOutreach = inject(AuthService).hasPermission('OUTREACH_SUBMIT');
  protected readonly canSeeOutreach = this.canSubmitOutreach || inject(AuthService).hasPermission('ANALYTICS_CHURCH');
  private readonly me = inject(AuthService).user;
  protected myId(): string | null { return this.me()?.id ?? null; }
  private categories: Category[] = [];

  constructor() {
    this.api.categories().subscribe({ next: c => (this.categories = c), error: () => (this.categories = []) });
    effect(() => { this.id(); this.load(); });
  }

  protected roleLabel(r: MemberRole): string { return r === 'LEADER' ? 'Leader' : r === 'COORDINATOR' ? 'Coordinator' : 'Member'; }

  private load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.api.get(this.id()).subscribe({
      next: m => { this.ministry.set(m); this.loading.set(false); this.loadMembers(); },
      error: e => { this.error.set(errorMessage(e, 'Department not found.')); this.loading.set(false); },
    });
  }

  private loadMembers(): void {
    this.membersLoading.set(true);
    this.api.members(this.id(), this.includeFormer()).subscribe({
      next: p => { this.members.set(p.items); this.memberPage.set(0); this.membersLoading.set(false); },
      error: e => { this.toast.error(errorMessage(e)); this.membersLoading.set(false); },
    });
  }

  private refresh(): void {
    this.api.get(this.id()).subscribe(m => this.ministry.set(m));
    this.loadMembers();
  }

  protected toggleFormer(): void { this.includeFormer.update(v => !v); this.loadMembers(); }

  protected edit(m: Ministry): void {
    this.dialog.open(MinistryFormDialog, { data: { categories: this.categories, ministry: m, profileOnly: !m.canManage }, width: '560px', autoFocus: 'first-tabbable' })
      .afterClosed().subscribe((u: Ministry | undefined) => { if (u) { this.toast.success('Department updated.'); this.refresh(); } });
  }

  protected assignLeader(m: Ministry): void {
    this.dialog.open(AssignLeaderDialog, { data: { ministry: m }, width: '480px' }).afterClosed()
      .subscribe((u: Ministry | undefined) => { if (u) { this.toast.success('Leader updated.'); this.refresh(); } });
  }

  protected toggleActive(m: Ministry): void {
    const next = m.status !== 'ACTIVE';
    this.confirm.ask({
      title: next ? 'Activate department?' : 'Deactivate department?',
      message: next ? `${m.name} will accept new members and activities again.` : `${m.name} will stop accepting new members. All history is kept.`,
      confirmLabel: next ? 'Activate' : 'Deactivate', danger: !next,
    }).subscribe(ok => ok && this.api.setActive(m.id, next).subscribe({
      next: () => { this.toast.success(next ? 'Department activated.' : 'Department deactivated.'); this.refresh(); },
      error: e => this.toast.error(errorMessage(e)),
    }));
  }

  protected addMember(m: Ministry): void {
    this.dialog.open(AddMemberDialog, { data: { ministryId: m.id }, width: '520px' }).afterClosed()
      .subscribe(added => { if (added) { this.toast.success('Member added.'); this.refresh(); } });
  }

  protected setRole(m: Ministry, p: Member, role: MemberRole): void {
    this.api.changeRole(m.id, p.userId, role).subscribe({
      next: () => { this.toast.success('Role updated.'); this.loadMembers(); },
      error: e => { this.toast.error(errorMessage(e)); this.loadMembers(); },
    });
  }

  protected remove(m: Ministry, p: Member): void {
    this.confirm.ask({ title: 'Remove member?', message: `${p.name} will be marked as having left ${m.name}. Their history is kept.`,
                       confirmLabel: 'Remove', danger: true })
      .subscribe(ok => ok && this.api.removeMember(m.id, p.userId).subscribe({
        next: () => { this.toast.success('Member removed.'); this.refresh(); },
        error: e => this.toast.error(errorMessage(e)),
      }));
  }
}
