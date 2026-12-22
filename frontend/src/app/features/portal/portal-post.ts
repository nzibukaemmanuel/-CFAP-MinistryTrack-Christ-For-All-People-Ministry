import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { PortalPost, mediaUrl } from './portal.api';

/** Embeds are only ever built by the server from accepted services; the page double-checks the host before trusting the address. */
const EMBED_HOSTS = [/^https:\/\/www\.youtube-nocookie\.com\/embed\//, /^https:\/\/player\.vimeo\.com\/video\//, /^https:\/\/www\.facebook\.com\/plugins\/video\.php\?/];

/** One post on the public portal: text, live broadcast, photos, videos and audio. */
@Component({
  selector: 'app-portal-post',
  imports: [DatePipe],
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
        <p class="whitespace-pre-line text-sm leading-relaxed">{{ post().body }}</p>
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
      @for (m of audios(); track m.id) {
        <div class="px-4 pb-4"><audio controls preload="metadata" class="w-full" [attr.aria-label]="m.caption || m.fileName"><source [src]="url(m.id)" [type]="m.contentType" /></audio>
          @if (m.caption) { <p class="mt-1 text-xs text-muted">{{ m.caption }}</p> }</div>
      }
    </article>`,
})
export class PortalPostCard {
  readonly post = input.required<PortalPost>();
  private readonly sanitizer = inject(DomSanitizer);

  protected readonly images = computed(() => this.post().media.filter(m => m.type === 'IMAGE'));
  protected readonly videos = computed(() => this.post().media.filter(m => m.type === 'VIDEO'));
  protected readonly audios = computed(() => this.post().media.filter(m => m.type === 'AUDIO'));
  protected readonly embed = computed<SafeResourceUrl | null>(() => {
    const u = this.post().embedUrl;
    return u && EMBED_HOSTS.some(r => r.test(u)) ? this.sanitizer.bypassSecurityTrustResourceUrl(u) : null;
  });
  protected url(id: string): string { return mediaUrl(id); }
}
