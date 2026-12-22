import { ChangeDetectionStrategy, Component, ElementRef, OnDestroy, computed, inject, signal, viewChild } from '@angular/core';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';

type Mode = 'video' | 'audio';
const VIDEO_TYPES = ['video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus', 'video/webm', 'video/mp4'];
const AUDIO_TYPES = ['audio/webm;codecs=opus', 'audio/webm', 'audio/ogg;codecs=opus', 'audio/mp4'];
/** Keeps a recording under the server's 150 MB video limit (about 1.5 Mbit/s). */
const MAX_VIDEO_SECONDS = 12 * 60;
const MAX_AUDIO_SECONDS = 60 * 60;

/** Records the camera and microphone (or just the microphone) in the browser, and hands back a file ready to upload. */
@Component({
  selector: 'app-recorder-dialog',
  imports: [MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Record now</h2>
    <mat-dialog-content>
      @if (!supported) {
        <p role="alert" class="text-danger">Recording needs a modern browser and a secure (https) address. Upload a file instead.</p>
      } @else {
        <div class="mb-3 flex gap-2" role="group" aria-label="What to record">
          <button type="button" class="btn-ghost" [class.font-semibold]="mode() === 'video'" [attr.aria-pressed]="mode() === 'video'" [disabled]="busy()" (click)="setMode('video')">Video</button>
          <button type="button" class="btn-ghost" [class.font-semibold]="mode() === 'audio'" [attr.aria-pressed]="mode() === 'audio'" [disabled]="busy()" (click)="setMode('audio')">Audio only</button>
        </div>
        @if (error()) { <p role="alert" class="mb-2 text-sm text-danger">{{ error() }}</p> }
        @if (resultUrl(); as url) {
          @if (mode() === 'video') { <video [src]="url" controls playsinline class="w-full rounded-lg bg-black"></video> }
          @else { <audio [src]="url" controls class="w-full"></audio> }
          <p class="mt-2 text-sm text-muted">Recorded {{ time() }} · {{ sizeText() }}</p>
        } @else {
          <div class="overflow-hidden rounded-lg bg-black">
            @if (mode() === 'video') { <video #preview muted playsinline class="aspect-video w-full object-cover"></video> }
            @else { <div class="flex aspect-video items-center justify-center text-white/80">{{ stream() ? 'Microphone is ready' : 'Microphone is off' }}</div> }
          </div>
          <p class="mt-2 text-sm" aria-live="polite">
            @if (recording()) { <span class="font-semibold text-danger">&#9679; Recording {{ time() }}</span> } @else if (stream()) { Ready. Press Record to begin. } @else { Allow access to start. }
          </p>
        }
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end" class="gap-2">
      <button type="button" class="btn-ghost" (click)="cancel()">Cancel</button>
      @if (supported) {
        @if (resultUrl()) {
          <button type="button" class="btn-ghost" (click)="again()">Record again</button>
          <button type="button" class="btn-primary" (click)="use()">Use this recording</button>
        } @else if (recording()) {
          <button type="button" class="btn-danger" (click)="stop()">Stop</button>
        } @else if (stream()) {
          <button type="button" class="btn-primary" (click)="start()">Record</button>
        } @else {
          <button type="button" class="btn-primary" (click)="open()">{{ mode() === 'video' ? 'Allow camera and microphone' : 'Allow microphone' }}</button>
        }
      }
    </mat-dialog-actions>`,
})
export class RecorderDialog implements OnDestroy {
  private readonly ref = inject<MatDialogRef<RecorderDialog, File | undefined>>(MatDialogRef);
  private readonly preview = viewChild<ElementRef<HTMLVideoElement>>('preview');

  protected readonly supported = typeof navigator !== 'undefined' && !!navigator.mediaDevices?.getUserMedia && typeof MediaRecorder !== 'undefined' && window.isSecureContext;
  protected readonly mode = signal<Mode>('video');
  protected readonly stream = signal<MediaStream | null>(null);
  protected readonly recording = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly resultUrl = signal<string | null>(null);
  protected readonly seconds = signal(0);
  protected readonly time = computed(() => `${Math.floor(this.seconds() / 60)}:${String(this.seconds() % 60).padStart(2, '0')}`);
  protected readonly busy = computed(() => this.recording() || !!this.resultUrl());
  protected readonly sizeText = signal('');

  private recorder?: MediaRecorder;
  private chunks: Blob[] = [];
  private timer?: ReturnType<typeof setInterval>;
  private file?: File;

  protected setMode(m: Mode): void { this.release(); this.mode.set(m); this.error.set(null); }

  protected async open(): Promise<void> {
    this.error.set(null);
    try {
      const s = await navigator.mediaDevices.getUserMedia(this.mode() === 'video' ? { video: { facingMode: 'user' }, audio: true } : { audio: true });
      this.stream.set(s);
      setTimeout(() => { const v = this.preview()?.nativeElement; if (v) { v.srcObject = s; void v.play(); } });
    } catch (e) {
      const name = (e as DOMException).name;
      this.error.set(name === 'NotAllowedError' ? 'Access was refused. Allow the camera and microphone in the browser and try again.'
        : name === 'NotFoundError' ? 'No camera or microphone was found on this device.' : 'The camera or microphone could not be opened.');
    }
  }

  protected start(): void {
    const s = this.stream();
    if (!s) return;
    const mime = (this.mode() === 'video' ? VIDEO_TYPES : AUDIO_TYPES).find(t => MediaRecorder.isTypeSupported(t));
    this.chunks = [];
    this.recorder = new MediaRecorder(s, { ...(mime ? { mimeType: mime } : {}), ...(this.mode() === 'video' ? { videoBitsPerSecond: 1_500_000 } : { audioBitsPerSecond: 64_000 }) });
    this.recorder.ondataavailable = e => { if (e.data.size > 0) this.chunks.push(e.data); };
    this.recorder.onstop = () => this.finish(this.recorder?.mimeType || mime || '');
    this.recorder.start(1000);
    this.seconds.set(0);
    this.recording.set(true);
    const limit = this.mode() === 'video' ? MAX_VIDEO_SECONDS : MAX_AUDIO_SECONDS;
    this.timer = setInterval(() => { this.seconds.update(v => v + 1); if (this.seconds() >= limit) this.stop(); }, 1000);
  }

  protected stop(): void {
    clearInterval(this.timer);
    if (this.recorder && this.recorder.state !== 'inactive') this.recorder.stop();
    this.recording.set(false);
  }

  private finish(mime: string): void {
    const base = mime.split(';')[0];
    const audio = this.mode() === 'audio';
    const ext = base.includes('webm') ? (audio ? 'weba' : 'webm') : base.includes('mp4') ? (audio ? 'm4a' : 'mp4') : base.includes('ogg') ? 'ogg' : audio ? 'weba' : 'webm';
    const blob = new Blob(this.chunks, { type: base || (audio ? 'audio/webm' : 'video/webm') });
    const stamp = new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-');
    this.file = new File([blob], `recording-${stamp}.${ext}`, { type: blob.type });
    this.sizeText.set(`${(blob.size / 1048576).toFixed(1)} MB`);
    this.resultUrl.set(URL.createObjectURL(blob));
    this.stopTracks();
  }

  protected again(): void {
    const u = this.resultUrl();
    if (u) URL.revokeObjectURL(u);
    this.resultUrl.set(null); this.file = undefined; this.seconds.set(0);
  }

  protected use(): void { this.ref.close(this.file); }
  protected cancel(): void { this.ref.close(undefined); }
  ngOnDestroy(): void { clearInterval(this.timer); this.release(); const u = this.resultUrl(); if (u) URL.revokeObjectURL(u); }

  private stopTracks(): void { this.stream()?.getTracks().forEach(t => t.stop()); this.stream.set(null); }
  private release(): void { if (this.recorder && this.recorder.state !== 'inactive') { this.recorder.onstop = null; this.recorder.stop(); } this.recording.set(false); clearInterval(this.timer); this.stopTracks(); }
}
