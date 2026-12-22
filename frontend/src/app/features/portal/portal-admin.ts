import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { AuthService } from '../../core/auth/auth.service';
import { RouterLink } from '@angular/router';
import { PageResponse } from '../../core/models/api.models';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { PAGE_SIZE, Pager, slicePage } from '../../shared/components/pager';
import { RowAction, RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { PortalApi, PortalPost, PostKind, StaffEvent } from './portal.api';
import { PortalPostDialog } from './portal-post-dialog';
import { ReasonDialog } from './reason-dialog';
import { SignupsDialog } from './signups-dialog';

type Tab = 'ANNOUNCEMENT' | 'EVENT' | 'SERMON' | 'HIGHLIGHT' | 'UPDATE,LIVE' | 'PENDING' | 'EVENTS';
const TABS: [Tab, string][] = [['ANNOUNCEMENT', 'Announcements'], ['EVENT', 'Posted events'], ['SERMON', 'Sermons'], ['HIGHLIGHT', 'Highlights and stories'], ['UPDATE,LIVE', 'Updates and live'], ['PENDING', 'Awaiting review'], ['EVENTS', 'Activity events']];

/** Staff page to manage what the public members portal shows. */
@Component({
  selector: 'app-portal-admin',
  imports: [DatePipe, Pager, RowActions, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div class="flex flex-wrap items-end justify-between gap-3">
        <div><h2 class="text-2xl font-bold">Members portal</h2>
          <p class="text-sm text-muted">{{ manager ? 'Everything published here is visible to anyone, without signing in.' : 'Write a post for your department, then send it for review. The pastor decides what goes public.' }} <a routerLink="/" target="_blank" class="underline">Open the portal</a></p></div>
        @if (tab() !== 'EVENTS' && tab() !== 'PENDING') { <button type="button" class="btn-primary" (click)="edit()">{{ manager ? 'New post' : 'New proposal' }}</button> }
      </div>
      <div role="tablist" class="flex flex-wrap gap-1 border-b border-line">
        @for (t of tabs; track t[0]) {
          <button type="button" role="tab" [attr.aria-selected]="tab() === t[0]" (click)="switchTab(t[0])"
                  class="-mb-px border-b-2 px-4 py-2 text-sm" [class.border-brand]="tab() === t[0]" [class.font-semibold]="tab() === t[0]" [class.border-transparent]="tab() !== t[0]">{{ t[1] }}</button>
        }
      </div>
      @if (error()) { <p role="alert" class="text-sm text-danger">{{ error() }}</p> }

      @if (tab() !== 'EVENTS') {
        <div class="card overflow-x-auto">
          <table class="w-full text-left text-sm">
            <thead><tr class="border-b border-line text-muted"><th class="p-3">Title</th><th class="p-3">Type</th><th class="p-3">Status</th><th class="p-3">Media</th><th class="p-3">Date</th><th class="p-3"><span class="sr-only">Actions</span></th></tr></thead>
            <tbody>
              @for (p of posts()?.items; track p.id) {
                <tr class="border-b border-line last:border-0">
                  <td class="p-3 font-medium">{{ p.title }}@if (p.liveNow) { <span class="badge ml-2">Live now</span> }<div class="text-xs font-normal text-muted">{{ p.department ?? 'Whole church' }}@if (manager && p.createdBy) { · by {{ p.createdBy }} }</div>
                    @if (p.reviewNote && p.status === 'DRAFT') { <div class="mt-1 text-xs font-normal text-danger">Returned: {{ p.reviewNote }}</div> }</td>
                  <td class="p-3">{{ kindLabel(p.kind) }}</td>
                  <td class="p-3"><span class="badge">{{ statusLabel(p.status) }}</span></td>
                  <td class="p-3">{{ p.media.length }}</td>
                  <td class="p-3 whitespace-nowrap">{{ (p.publishedAt ?? p.createdAt) | date: 'mediumDate' }}</td>
                  <td class="p-3 text-right"><app-row-actions [items]="actions(p)" [label]="'Actions for ' + p.title" /></td>
                </tr>
              } @empty { <tr><td colspan="6" class="p-4 text-muted">Nothing here yet.</td></tr> }
            </tbody>
          </table>
          @if (posts(); as p) { <div class="border-t border-line p-3"><app-pager [page]="p.page" [total]="p.totalItems" noun="post" (pageChange)="go($event)" /></div> }
        </div>
      } @else {
        <div class="card overflow-x-auto">
          <p class="p-3 text-sm text-muted">Approved and running activities are shown on the portal with title, department, time and place only. Hide any you do not want public.</p>
          <table class="w-full text-left text-sm">
            <thead><tr class="border-b border-line text-muted"><th class="p-3">Event</th><th class="p-3">Department</th><th class="p-3">When</th><th class="p-3">On portal</th><th class="p-3"><span class="sr-only">Actions</span></th></tr></thead>
            <tbody>
              @for (e of eventPage(); track e.id) {
                <tr class="border-b border-line last:border-0">
                  <td class="p-3 font-medium">{{ e.title }}</td><td class="p-3">{{ e.department }}</td>
                  <td class="p-3 whitespace-nowrap">{{ e.startAt | date: 'medium' }}</td>
                  <td class="p-3">{{ e.visible ? 'Shown' : 'Hidden' }}</td>
                  <td class="p-3 text-right"><app-row-actions [items]="[{ label: e.visible ? 'Hide from portal' : 'Show on portal', run: () => toggle(e) }]" [label]="'Actions for ' + e.title" /></td>
                </tr>
              } @empty { <tr><td colspan="5" class="p-4 text-muted">No upcoming approved events.</td></tr> }
            </tbody>
          </table>
          <div class="border-t border-line p-3"><app-pager [page]="eventPageNo()" [total]="events().length" noun="event" (pageChange)="eventPageNo.set($event)" /></div>
        </div>
      }
    </section>`,
})
export class PortalAdmin {
  private readonly api = inject(PortalApi);
  private readonly dialog = inject(MatDialog);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);

  private readonly auth = inject(AuthService);
  protected readonly manager = this.auth.hasPermission('PORTAL_MANAGE');
  protected readonly tabs = TABS.filter(t => this.manager || t[0] !== 'EVENTS');
  protected readonly tab = signal<Tab>('ANNOUNCEMENT');
  protected readonly posts = signal<PageResponse<PortalPost> | null>(null);
  protected readonly events = signal<StaffEvent[]>([]);
  protected readonly eventPageNo = signal(0);
  protected readonly error = signal<string | null>(null);
  private pageNo = 0;
  /** Switching tabs quickly must not let a slow, older answer replace the newer one. */
  private seq = 0;

  constructor() { this.load(); }

  protected eventPage(): StaffEvent[] { return slicePage(this.events(), this.eventPageNo()); }
  protected kindLabel(k: PostKind): string { return { EVENT: 'Event', ANNOUNCEMENT: 'Announcement', HIGHLIGHT: 'Highlight', UPDATE: 'Update', LIVE: 'Live', SERMON: 'Sermon' }[k]; }
  protected statusLabel(s: string): string { return { DRAFT: 'Draft', PENDING: 'Awaiting review', PUBLISHED: 'Published', ARCHIVED: 'Archived' }[s] ?? s; }
  protected switchTab(t: Tab): void { this.tab.set(t); this.pageNo = 0; this.load(); }
  protected go(p: number): void { this.pageNo = p; this.load(); }

  protected actions(p: PortalPost): RowAction[] {
    const locked = !this.manager && p.status !== 'DRAFT';
    return [
      { label: 'Who is coming', hidden: p.kind !== 'EVENT' || p.status !== 'PUBLISHED', run: () => this.dialog.open(SignupsDialog, { data: { title: p.title, postId: p.id }, width: '640px', maxHeight: '90vh', autoFocus: 'dialog' }) },
      { label: locked ? 'View' : 'Edit and add media', run: () => this.edit(p) },
      { label: 'Send for review', hidden: this.manager || p.status !== 'DRAFT', run: () => this.send(p) },
      { label: 'Publish', hidden: !this.manager || p.status === 'PUBLISHED' || p.status === 'ARCHIVED', run: () => this.change(p, 'publish', 'Post published.') },
      { label: 'Send back with a reason', hidden: !this.manager || p.status !== 'PENDING', run: () => this.sendBack(p) },
      { label: 'Move back to draft', hidden: !this.manager || p.status !== 'PUBLISHED', run: () => this.change(p, 'unpublish', 'Post is no longer public.') },
      { label: 'Archive', danger: true, hidden: !this.manager || p.status === 'ARCHIVED', run: () => this.archive(p) },
    ];
  }

  protected edit(post?: PortalPost): void {
    const kind = this.tab() === 'EVENT' ? 'EVENT' : this.tab() === 'SERMON' ? 'SERMON' : this.tab() === 'HIGHLIGHT' ? 'HIGHLIGHT' : this.tab() === 'UPDATE,LIVE' ? 'UPDATE' : 'ANNOUNCEMENT';
    this.dialog.open(PortalPostDialog, { data: { post, kind }, width: '640px', maxHeight: '90vh', autoFocus: 'dialog' })
      .afterClosed().subscribe(changed => { if (changed) this.load(); });
  }

  private change(p: PortalPost, a: 'publish' | 'unpublish' | 'archive', msg: string): void {
    this.api.setStatus(p.id, a).subscribe({ next: () => { this.toast.success(msg); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
  }

  private archive(p: PortalPost): void {
    this.confirm.ask({ title: 'Archive this post?', message: `“${p.title}” will disappear from the portal. It stays on record.`, confirmLabel: 'Archive', danger: true })
      .subscribe(ok => { if (ok) this.change(p, 'archive', 'Post archived.'); });
  }

  private send(p: PortalPost): void {
    this.api.submit(p.id).subscribe({ next: () => { this.toast.success('Sent to the pastor for review.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
  }

  private sendBack(p: PortalPost): void {
    this.dialog.open(ReasonDialog, { data: { title: 'Send back to the author', label: 'What should be changed?', confirm: 'Send back' }, width: '440px', autoFocus: 'dialog' })
      .afterClosed().subscribe((note: string | undefined) => {
        if (note) this.api.sendBack(p.id, note).subscribe({ next: () => { this.toast.success('Sent back to the author.'); this.load(); }, error: e => this.toast.error(errorMessage(e)) });
      });
  }

  protected toggle(e: StaffEvent): void {
    this.api.setVisibility(e.id, !e.visible).subscribe({ next: () => this.load(), error: err => this.toast.error(errorMessage(err)) });
  }

  private load(): void {
    this.error.set(null);
    const mine = ++this.seq;
    if (this.tab() === 'EVENTS') {
      this.api.staffEvents().subscribe({ next: l => { if (mine === this.seq) this.events.set(l); }, error: e => this.error.set(errorMessage(e)) });
    } else {
      this.api.posts(this.tab() === 'PENDING' ? '' : this.tab(), this.tab() === 'PENDING' ? 'PENDING' : '', this.pageNo, PAGE_SIZE).subscribe({ next: p => { if (mine === this.seq) this.posts.set(p); }, error: e => this.error.set(errorMessage(e)) });
    }
  }
}
