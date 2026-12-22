import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { PortalPost, mediaUrl } from './portal.api';
import { PortalSignup } from './portal-signup';

/** Embeds are only ever built by the server from accepted services; the page double-checks the host before trusting the address. */
const EMBED_HOSTS = [/^https:\/\/www\.youtube-nocookie\.com\/embed\//, /^https:\/\/player\.vimeo\.com\/video\//, /^https:\/\/www\.facebook\.com\/plugins\/video\.php\?/];

/** One post on the public portal: text, live broadcast, photos, videos and audio. */
@Component({
  selector: 'app-portal-post',
  imports: [DatePipe, PortalSignup],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <article class="card overflow-hidden">
      @if (embed(); as src) {
        <div class="relative aspect-video w-full bg-black">
          <iframe [src]="src" class="absolute inset-0 h-full w-full" title="Video" allow="autoplay; encrypted-media; picture-in-picture; fullscreen" allowfullscreen loading="lazy"></iframe>
        </div>
      }
      <div class="space-y-3 p-4">
        <div class="flex flex-wrap items-center gap-2">
          @if (post().liveNow) { <span class="badge bg-danger text-white">&#9679; Live now</span> }
          @if (post().department) { <span class="badge bg-brand/10 text-brand dark:text-white">{{ post().department }}</span> }
          @if (post().publishedAt) { <span class="text-xs text-muted">{{ post().publishedAt | date: 'mediumDate' }}</span> }
        </div>
        <h3 class="text-lg font-semibold">{{ post().title }}</h3>
        @if (post().eventAt) { <p class="text-sm font-medium">{{ post().eventAt | date: 'EEEE d MMMM, h:mm a' }}@if (post().location) { · {{ post().location }} }</p> }
        @if (post().series || post().speaker) { <p class="text-sm text-muted">@if (post().series) { Series: {{ post().series }} } @if (post().speaker) { · {{ post().speaker }} }</p> }
        <p class="whitespace-pre-line text-sm leading-relaxed">{{ post().body }}</p>
        @if (canSignUp()) { <app-portal-signup target="event-posts" [eventId]="post().id" /> }
        @if (post().activity) { <p class="text-xs text-muted">About: {{ post().activity }}</p> }
      </div>
      @if (images().length > 0) {
        <ul class="grid gap-1 px-4 pb-4" [class]="images().length === 1 ? 'grid-cols-1' : 'grid-cols-2 sm:grid-cols-3'">
          @for (m of images(); track m.id) {
            <li><a [href]="url(m.id)" target="_blank" rel="noopener" class="block overflow-hidden rounded-lg">
              <img [src]="url(m.id)" [alt]="m.caption || post().title" loading="lazy" class="h-full max-h-80 w-full object-cover" /></a>
              @if (m.caption) { <p class="mt-1 text-xs text-muted">{{ m.caption }}</p> }</li>
          }
        </ul>
      }
      @for (m of videos(); track m.id) {
        <div class="px-4 pb-4"><video controls preload="metadata" playsinline class="w-full rounded-lg bg-black" [attr.aria-label]="m.caption || m.fileName"><source [src]="url(m.id)" [type]="m.contentType" /></video>
          @if (m.caption) { <p class="mt-1 text-xs text-muted">{{ m.caption }}</p> }</div>
      }
      @if (files().length > 0) {
        <ul class="space-y-1 px-4 pb-4">
          @for (m of files(); track m.id) {
            <li><a [href]="url(m.id)" download class="flex items-center gap-2 rounded-lg border border-line px-3 py-2 text-sm hover:bg-brand/5">
              <svg class="h-5 w-5 shrink-0" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path d="M14 3H7a2 2 0 00-2 2v14a2 2 0 002 2h10a2 2 0 002-2V8zM14 3v5h5M12 11v6M9 14l3 3 3-3"/></svg>
              <span class="min-w-0 flex-1 truncate">{{ m.caption || m.fileName }}</span><span class="text-xs text-muted">{{ sizeText(m.size) }}</span></a></li>
          }
        </ul>
      }
      @for (m of audios(); track m.id) {
        <div class="px-4 pb-4"><audio controls preload="metadata" class="w-full" [attr.aria-label]="m.caption || m.fileName"><source [src]="url(m.id)" [type]="m.contentType" /></audio>
          @if (m.caption) { <p class="mt-1 text-xs text-muted">{{ m.caption }}</p> }</div>
      }
    </article>`,
})
export class PortalPostCard {
  readonly post = input.required<PortalPost>();
  private readonly sanitizer = inject(DomSanitizer);

  /** Visitors can say they are coming to an event that has not happened yet. */
  protected readonly canSignUp = computed(() => this.post().kind === 'EVENT' && this.post().status === 'PUBLISHED' && !!this.post().eventAt && new Date(this.post().eventAt!).getTime() > Date.now() - 6 * 3600_000);
  protected readonly images = computed(() => this.post().media.filter(m => m.type === 'IMAGE'));
  protected readonly videos = computed(() => this.post().media.filter(m => m.type === 'VIDEO'));
  protected readonly files = computed(() => this.post().media.filter(m => m.type === 'FILE'));
  protected sizeText(b: number): string { return b >= 1048576 ? (b / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(b / 1024)) + ' KB'; }
  protected readonly audios = computed(() => this.post().media.filter(m => m.type === 'AUDIO'));
  protected readonly embed = computed<SafeResourceUrl | null>(() => {
    const u = this.post().embedUrl;
    return u && EMBED_HOSTS.some(r => r.test(u)) ? this.sanitizer.bypassSecurityTrustResourceUrl(u) : null;
  });
  protected url(id: string): string { return mediaUrl(id); }
}
