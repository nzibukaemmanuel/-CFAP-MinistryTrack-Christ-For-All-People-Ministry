import { ChangeDetectionStrategy, Component, OnDestroy, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { ToastService } from '../../core/services/toast.service';
import { RowActions } from '../../shared/components/row-actions';
import { errorMessage } from '../../shared/util/errors';
import { AuthService } from '../../core/auth/auth.service';
import { Ministry, MinistriesApi } from '../ministries/ministries.api';
import { PortalApi, PortalMedia, PortalPost, PostKind } from './portal.api';
import { RecorderDialog } from './recorder-dialog';

export interface PostDialogData { post?: PortalPost; kind?: PostKind; }

const KINDS: [PostKind, string][] = [['ANNOUNCEMENT', 'Announcement'], ['HIGHLIGHT', 'Highlight or testimony'], ['UPDATE', 'Activity update'], ['LIVE', 'Live broadcast'], ['EVENT', 'Event'], ['SERMON', 'Sermon']];

/** Write a portal post, attach photos, videos and audio (uploaded or recorded in the browser) and set an optional live link. */
@Component({
  selector: 'app-portal-post-dialog',
  imports: [ReactiveFormsModule, MatDialogModule, RowActions],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>{{ post() ? 'Edit post' : 'New post' }}</h2>
    <mat-dialog-content class="!pt-2">
      @if (locked) { <p class="mb-3 rounded-lg bg-brand/10 p-3 text-sm">This post is waiting for review or already public, so it can only be viewed.</p> }
      <form id="post-form" [formGroup]="form" (ngSubmit)="save()" novalidate class="space-y-4">
        @if (error()) { <div role="alert" class="rounded-lg bg-danger/10 p-3 text-sm text-danger">{{ error() }}</div> }
        <div class="grid gap-4 sm:grid-cols-2">
          <div class="field"><label for="pp-kind">Type</label>
            <select id="pp-kind" class="input" formControlName="kind">@for (k of kinds; track k[0]) { <option [value]="k[0]">{{ k[1] }}</option> }</select></div>
          <div class="field"><label for="pp-dep">Department{{ manager ? ' (optional)' : '' }}</label>
            <select id="pp-dep" class="input" formControlName="ministryId">@if (manager) { <option value="">Whole church</option> }@for (m of ministries(); track m.id) { <option [value]="m.id">{{ m.name }}</option> }</select></div>
        </div>
        <div class="field"><label for="pp-title">Title</label>
          <input id="pp-title" class="input" formControlName="title" maxlength="150" [class.invalid]="bad('title')" />
          @if (bad('title')) { <p class="field-error">Enter a title (max 150 characters).</p> }</div>
        <div class="field"><label for="pp-body">Text</label>
          <textarea id="pp-body" class="input min-h-28" formControlName="body" maxlength="4000" [class.invalid]="bad('body')"></textarea>
          @if (bad('body')) { <p class="field-error">Write some text (max 4000 characters).</p> }</div>
        @if (form.controls.kind.value === 'EVENT') {
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="pp-when">Date and time</label><input id="pp-when" type="datetime-local" class="input" formControlName="eventAt" [class.invalid]="bad('eventAt')" />
              @if (bad('eventAt')) { <p class="field-error">Choose when the event happens.</p> }</div>
            <div class="field"><label for="pp-loc">Place</label><input id="pp-loc" class="input" formControlName="location" maxlength="200" /></div>
          </div>
        }
        @if (form.controls.kind.value === 'SERMON') {
          <div class="grid gap-4 sm:grid-cols-2">
            <div class="field"><label for="pp-series">Series (optional)</label><input id="pp-series" class="input" formControlName="series" maxlength="120" /></div>
            <div class="field"><label for="pp-speaker">Speaker (optional)</label><input id="pp-speaker" class="input" formControlName="speaker" maxlength="120" /></div>
          </div>
        }
        <div class="field"><label for="pp-exp">Hide after (optional)</label>
          <input id="pp-exp" type="datetime-local" class="input" formControlName="expiresAt" /></div>
        @if (manager) {
        <div class="field"><label for="pp-live">Live stream link (optional)</label>
          <input id="pp-live" type="url" class="input" formControlName="liveUrl" placeholder="https://www.youtube.com/watch?v=..." />
          <p class="mt-1 text-xs text-muted">YouTube, Vimeo or Facebook video links only. Start the broadcast there, then paste the link here.</p></div>
        <label class="flex items-center gap-2 text-sm"><input type="checkbox" formControlName="liveNow" /> We are live right now (shows a “Live now” badge)</label>
        }
      </form>

      <section class="mt-6 border-t border-line pt-4" aria-labelledby="pp-media-h">
        <h3 id="pp-media-h" class="font-semibold">Photos, videos and audio</h3>
        @if (!post()) { <p class="text-sm text-muted">Save the post first, then add media.</p> }
        @else if (!locked) {
          <div class="mt-2 flex flex-wrap gap-2">
            <input #picker type="file" class="hidden" multiple accept="image/*,video/*,audio/*,.pdf,.docx,.xlsx,.pptx,.txt" (change)="upload($event)" />
            <button type="button" class="btn-ghost" [disabled]="uploading()" (click)="picker.click()">Upload files</button>
            <button type="button" class="btn-ghost" [disabled]="uploading()" (click)="record()">Record video or audio</button>
          </div>
          <p class="mt-1 text-xs text-muted">Images up to 10 MB, files (PDF, Word, Excel, PowerPoint, text) up to 10 MB, audio up to 50 MB, video up to 150 MB.</p>
          @if (uploading()) { <p class="mt-2 text-sm" role="status">Uploading…</p> }
          @if (mediaError()) { <p role="alert" class="mt-2 text-sm text-danger">{{ mediaError() }}</p> }
          <ul class="mt-3 divide-y divide-line rounded-lg border border-line">
            @for (m of media(); track m.id) {
              <li class="flex items-center gap-3 p-2 text-sm">
                @if (thumbs()[m.id]; as t) {
                  @if (m.type === 'IMAGE') { <img [src]="t" alt="" class="h-12 w-12 rounded object-cover" /> }
                  @else if (m.type === 'VIDEO') { <video [src]="t" class="h-12 w-16 rounded bg-black object-cover" muted></video> }
                  @else if (m.type === 'AUDIO') { <audio [src]="t" controls class="h-10 w-48"></audio> }
                  @else { <span class="flex h-12 w-12 items-center justify-center rounded bg-brand/10 text-xs">FILE</span> }
                } @else { <span class="flex h-12 w-12 items-center justify-center rounded bg-brand/10 text-xs">{{ m.type }}</span> }
                <span class="min-w-0 flex-1 truncate">{{ m.fileName }}</span>
                <app-row-actions [items]="[{ label: 'Remove', danger: true, run: () => remove(m) }]" [label]="'Actions for ' + m.fileName" />
              </li>
            } @empty { <li class="p-3 text-muted">No media yet.</li> }
          </ul>
        }
      </section>
    </mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      <button type="button" class="btn-ghost" (click)="close()">{{ post() ? 'Done' : 'Cancel' }}</button>
      @if (!locked) {
      <button type="submit" form="post-form" class="btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : post() ? 'Save changes' : 'Save post' }}</button>
      }
    </mat-dialog-actions>`,
})
export class PortalPostDialog implements OnDestroy {
  private readonly data = inject<PostDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<PortalPostDialog, boolean>);
  private readonly api = inject(PortalApi);
  private readonly toast = inject(ToastService);
  private readonly dialog = inject(MatDialog);

  private readonly auth = inject(AuthService);
  protected readonly manager = this.auth.hasPermission('PORTAL_MANAGE');
  /** Proposers cannot go live and cannot change a post that is waiting for review or public. */
  protected readonly locked = !this.manager && !!this.data.post && this.data.post.status !== 'DRAFT';
  protected readonly kinds = KINDS.filter(k => this.manager || k[0] !== 'LIVE');
  protected readonly post = signal<PortalPost | undefined>(this.data.post);
  protected readonly media = signal<PortalMedia[]>(this.data.post?.media ?? []);
  protected readonly thumbs = signal<Record<string, string>>({});
  protected readonly ministries = signal<Ministry[]>([]);
  protected readonly saving = signal(false);
  protected readonly uploading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly mediaError = signal<string | null>(null);
  private changed = false;

  protected readonly form = inject(FormBuilder).nonNullable.group({
    kind: [(this.data.post?.kind ?? this.data.kind ?? 'ANNOUNCEMENT') as PostKind],
    title: [this.data.post?.title ?? '', [Validators.required, Validators.maxLength(150)]],
    body: [this.data.post?.body ?? '', [Validators.required, Validators.maxLength(4000)]],
    ministryId: [this.data.post?.ministryId ?? ''],
    expiresAt: [toLocal(this.data.post?.expiresAt)],
    liveUrl: [this.data.post?.liveUrl ?? ''],
    liveNow: [this.data.post?.liveNow ?? false],
    eventAt: [toLocal(this.data.post?.eventAt)],
    location: [this.data.post?.location ?? ''],
    series: [this.data.post?.series ?? ''],
    speaker: [this.data.post?.speaker ?? ''],
  });

  constructor() {
    if (this.locked) this.form.disable();
    inject(MinistriesApi).list({ status: 'ACTIVE', page: 0, size: 100 }).subscribe({ next: p => this.ministries.set(this.manager ? p.items : p.items.filter(m => m.leader?.id === this.auth.user()?.id)) });
    this.media().forEach(m => this.loadThumb(m));
  }

  ngOnDestroy(): void { Object.values(this.thumbs()).forEach(u => URL.revokeObjectURL(u)); }

  protected bad(n: 'title' | 'body' | 'eventAt'): boolean {
    if (n === 'eventAt') { const c = this.form.controls.eventAt; return this.form.controls.kind.value === 'EVENT' && !c.value && (c.touched || c.dirty); } const c = this.form.controls[n]; return c.invalid && (c.touched || c.dirty); }

  protected save(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    if (!this.manager && !v.ministryId) { this.error.set('Choose the department this post is for.'); return; }
    if (!v.title.trim() || !v.body.trim()) { this.error.set('Title and text cannot be blank.'); return; }
    if (v.kind === 'EVENT' && !v.eventAt) { this.form.controls.eventAt.markAsTouched(); return; }
    const body = {
      kind: v.kind, title: v.title.trim(), body: v.body.trim(), ministryId: v.ministryId || null,
      expiresAt: v.expiresAt ? new Date(v.expiresAt).toISOString() : null, liveUrl: v.liveUrl.trim() || null, liveNow: v.liveNow,
      eventAt: v.kind === 'EVENT' && v.eventAt ? new Date(v.eventAt).toISOString() : null, location: v.kind === 'EVENT' ? v.location.trim() || null : null,
      series: v.kind === 'SERMON' ? v.series.trim() || null : null, speaker: v.kind === 'SERMON' ? v.speaker.trim() || null : null,
    };
    this.saving.set(true); this.error.set(null);
    const p = this.post();
    (p ? this.api.update(p.id, body) : this.api.create(body)).subscribe({
      next: saved => {
        this.saving.set(false); this.changed = true; this.post.set(saved);
        this.toast.success(p ? 'Post saved.' : 'Post saved as a draft. You can add photos and videos now.');
      },
      error: e => { this.saving.set(false); this.error.set(errorMessage(e)); },
    });
  }

  protected upload(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const files = Array.from(input.files ?? []);
    input.value = '';
    void this.send(files);
  }

  protected record(): void {
    this.dialog.open<RecorderDialog, void, File | undefined>(RecorderDialog, { width: '560px', disableClose: true, autoFocus: false })
      .afterClosed().subscribe(f => { if (f) void this.send([f]); });
  }

  private async send(files: File[]): Promise<void> {
    const p = this.post();
    if (!p || files.length === 0) return;
    this.uploading.set(true); this.mediaError.set(null);
    for (const f of files) {
      try {
        const m = await new Promise<PortalMedia>((res, rej) => this.api.addMedia(p.id, f).subscribe({ next: res, error: rej }));
        this.media.update(l => [...l, m]); this.changed = true; this.loadThumb(m);
      } catch (e) { this.mediaError.set(`${f.name}: ${errorMessage(e)}`); }
    }
    this.uploading.set(false);
  }

  protected remove(m: PortalMedia): void {
    const p = this.post();
    if (!p) return;
    this.api.removeMedia(p.id, m.id).subscribe({
      next: () => { this.media.update(l => l.filter(x => x.id !== m.id)); this.changed = true; },
      error: e => this.mediaError.set(errorMessage(e)),
    });
  }

  private loadThumb(m: PortalMedia): void {
    this.api.preview(m.id).subscribe({ next: b => this.thumbs.update(t => ({ ...t, [m.id]: URL.createObjectURL(b) })) });
  }

  protected close(): void { this.ref.close(this.changed); }
}

function toLocal(iso?: string): string {
  if (!iso) return '';
  const d = new Date(iso);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}
