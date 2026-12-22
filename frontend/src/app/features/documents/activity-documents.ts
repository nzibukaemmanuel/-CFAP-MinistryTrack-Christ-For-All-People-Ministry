import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { ToastService } from '../../core/services/toast.service';
import { errorMessage } from '../../shared/util/errors';
import { ActivityDocument, DocumentsApi } from './documents.api';

/** Supporting documents and evidence for an activity. Removal needs a reason and keeps the audit trail. */
@Component({
  selector: 'app-activity-documents',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card">
      <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line p-4">
        <h3 class="font-semibold">{{ heading() }}</h3>
        @if (canUpload()) {
          <div class="flex flex-wrap items-center gap-2">
            @if (withKind()) {
              <label class="sr-only" for="doc-kind">Document kind</label>
              <select id="doc-kind" class="input w-auto" #kind><option value="SUPPORTING">Supporting</option><option value="EVIDENCE">Evidence</option></select>
            }
            <label class="btn-primary cursor-pointer" [class.opacity-60]="busy()">
              {{ busy() ? 'Uploading...' : 'Upload file' }}
              <input type="file" class="sr-only" aria-label="Upload a document" [disabled]="busy()"
                     accept=".pdf,.png,.jpg,.jpeg,.docx,.xlsx,.pptx,.txt" (change)="pick($event, withKind() ? kindValue() : null)" />
            </label>
          </div>
        }
      </div>
      @if (error()) { <p role="alert" class="p-4 text-sm text-danger">{{ error() }}</p> }
      @if (docs().length === 0) { <p class="p-4 text-sm text-muted">No documents yet. PDF, images, Office files and text, up to 10 MB.</p> }
      <ul class="divide-y divide-line">
        @for (d of docs(); track d.id) {
          <li class="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
            <div>
              <button type="button" class="font-medium text-brand underline" (click)="download(d)">{{ d.fileName }}</button>
              <span class="ml-2 rounded bg-brand/10 px-1.5 py-0.5 text-xs">{{ label(d.kind) }}</span>
              <p class="text-xs text-muted">{{ size(d.sizeBytes) }} · {{ d.uploadedBy }} · {{ d.uploadedAt | date: 'mediumDate' }}</p>
            </div>
            @if (d.canRemove) {
              @if (removing() === d.id) {
                <form class="flex items-center gap-2" (submit)="$event.preventDefault(); remove(d, reason.value)">
                  <label class="sr-only" [for]="'why-' + d.id">Reason for removing</label>
                  <input [id]="'why-' + d.id" #reason class="input" placeholder="Reason" required maxlength="500" />
                  <button type="submit" class="btn-primary">Remove</button>
                  <button type="button" class="btn-ghost" (click)="removing.set(null)">Cancel</button>
                </form>
              } @else { <button type="button" class="btn-ghost" (click)="removing.set(d.id)">Remove</button> }
            }
          </li>
        }
      </ul>
    </div>`,
})
export class ActivityDocumentsPanel {
  /** API path of the collection, e.g. /api/v1/activities/{id}/documents or /api/v1/reports/{id}/attachments. */
  readonly basePath = input.required<string>();
  readonly heading = input('Documents');
  readonly withKind = input(true);
  readonly canUpload = input(false);
  private readonly api = inject(DocumentsApi);
  private readonly toast = inject(ToastService);
  protected readonly docs = signal<ActivityDocument[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly removing = signal<string | null>(null);

  constructor() { effect(() => this.load()); }

  private load(): void {
    this.api.list(this.basePath()).subscribe({ next: d => { this.docs.set(d); this.error.set(null); }, error: e => this.error.set(errorMessage(e)) });
  }

  protected size(b: number): string { return b >= 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1024))} KB`; }

  protected kindValue(): string { return (document.getElementById('doc-kind') as HTMLSelectElement | null)?.value ?? 'SUPPORTING'; }
  protected label(k: string): string { return ({ EVIDENCE: 'Evidence', SUPPORTING: 'Supporting', PHOTO: 'Photo', FILE: 'File' } as Record<string, string>)[k] ?? k; }

  protected pick(ev: Event, kind: string | null): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    if (file.size > 10 * 1024 * 1024) { this.error.set('Files can be at most 10 MB.'); input.value = ''; return; }
    this.busy.set(true); this.error.set(null);
    this.api.upload(this.basePath(), file, kind).subscribe({
      next: () => { this.busy.set(false); input.value = ''; this.toast.success('Document uploaded.'); this.load(); },
      error: e => { this.busy.set(false); input.value = ''; this.error.set(errorMessage(e)); },
    });
  }

  protected download(d: ActivityDocument): void {
    this.api.download(this.basePath(), d).subscribe({ error: e => this.toast.error(errorMessage(e)) });
  }

  protected remove(d: ActivityDocument, reason: string): void {
    if (!reason.trim()) return;
    this.api.remove(this.basePath(), d.id, reason.trim()).subscribe({
      next: () => { this.removing.set(null); this.toast.success('Document removed.'); this.load(); },
      error: e => this.toast.error(errorMessage(e)),
    });
  }
}
