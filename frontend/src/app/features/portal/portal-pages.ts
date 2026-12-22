import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, of } from 'rxjs';
import { Pager, slicePage } from '../../shared/components/pager';
import { EngagementApi, Visit } from './engagement.api';
import { PortalDepartment, PortalEvent, PortalPost, PortalApi } from './portal.api';
import { PortalSignup } from './portal-signup';
import { PortalPostCard } from './portal-post';

/** Home: what is live now, then the latest news, events, photos and stories. */
@Component({
  selector: 'app-portal-home',
  imports: [DatePipe, RouterLink, PortalPostCard],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (live().length > 0) {
      <section aria-labelledby="live-h" class="space-y-3">
        <h2 id="live-h" class="text-xl font-bold">Live now</h2>
        <div class="grid gap-4 lg:grid-cols-2">@for (p of live(); track p.id) { <app-portal-post [post]="p" /> }</div>
      </section>
    }
    <section class="rounded-2xl bg-brand p-6 text-white sm:p-10">
      <h2 class="text-2xl font-bold sm:text-3xl">Welcome</h2>
      <p class="mt-2 max-w-2xl text-white/85">News, upcoming events, photos, videos and live services from our church family.</p>
      @if (next(); as n) {
        <p class="mt-5 text-sm uppercase tracking-wide text-white/70">Next event</p>
        <p class="text-lg font-semibold">{{ n.title }}</p>
        <p class="text-white/85" aria-live="off">{{ countdown() }}</p>
      }
    </section>

    @if (loading()) { <div class="skeleton h-40 w-full"></div> }
    @else {

      <div class="grid gap-6 lg:grid-cols-3">
        <section aria-labelledby="news-h" class="space-y-3 lg:col-span-2">
          <div class="flex items-center justify-between"><h2 id="news-h" class="text-xl font-bold">Latest news</h2><a routerLink="/news" class="text-sm underline">All news</a></div>
          @for (p of news().slice(0, 3); track p.id) { <app-portal-post [post]="p" /> } @empty { <p class="text-muted">No announcements right now.</p> }
        </section>
        <section aria-labelledby="events-h" class="space-y-3">
          <div class="flex items-center justify-between"><h2 id="events-h" class="text-xl font-bold">Upcoming events</h2><a routerLink="/events" class="text-sm underline">All events</a></div>
          <ul class="space-y-2">
            @for (p of eventPosts().slice(0, 3); track p.id) {
              <li class="card p-3"><p class="font-medium">{{ p.title }}</p>
                <p class="text-xs text-muted">{{ p.eventAt | date: 'EEE d MMM, h:mm a' }}@if (p.location) { · {{ p.location }} }</p></li>
            }
            @for (e of events().slice(0, 5); track e.id) {
              <li class="card p-3"><p class="font-medium">{{ e.title }}</p>
                <p class="text-xs text-muted">{{ e.startAt | date: 'EEE d MMM, h:mm a' }}@if (e.location) { · {{ e.location }} }</p>
                <p class="text-xs text-muted">{{ e.department }}</p></li>
            }
            @if (events().length === 0 && eventPosts().length === 0) { <li class="text-muted">No upcoming events.</li> }
          </ul>
        </section>
      </div>

      @if (hasVisit()) {
        <section aria-labelledby="visit-h" class="card space-y-2 p-5">
          <h2 id="visit-h" class="text-xl font-bold">Visit us</h2>
          <dl class="grid gap-3 sm:grid-cols-3 text-sm">
            @if (visit().address) { <div><dt class="font-semibold">Address</dt><dd class="whitespace-pre-line">{{ visit().address }}</dd>
              @if (visit().mapUrl) { <dd><a [href]="visit().mapUrl" target="_blank" rel="noopener noreferrer" class="underline">Open the map</a></dd> }</div> }
            @if (visit().serviceTimes) { <div><dt class="font-semibold">Service times</dt><dd class="whitespace-pre-line">{{ visit().serviceTimes }}</dd></div> }
            @if (visit().phone) { <div><dt class="font-semibold">Phone</dt><dd><a [href]="'tel:' + visit().phone" class="underline">{{ visit().phone }}</a></dd></div> }
          </dl>
        </section>
      }

      @if (gallery().length > 0) {
        <section aria-labelledby="gal-h" class="space-y-3">
          <div class="flex items-center justify-between"><h2 id="gal-h" class="text-xl font-bold">Photos and videos</h2><a routerLink="/gallery" class="text-sm underline">Open the gallery</a></div>
          <div class="grid gap-4 md:grid-cols-2">@for (p of gallery().slice(0, 2); track p.id) { <app-portal-post [post]="p" /> }</div>
        </section>
      }
      @if (stories().length > 0) {
        <section aria-labelledby="st-h" class="space-y-3">
          <div class="flex items-center justify-between"><h2 id="st-h" class="text-xl font-bold">Stories</h2><a routerLink="/stories" class="text-sm underline">All stories</a></div>
          <div class="grid gap-4 md:grid-cols-2">@for (p of stories().slice(0, 2); track p.id) { <app-portal-post [post]="p" /> }</div>
        </section>
      }
    }`,
})
export class PortalHome {
  private readonly api = inject(PortalApi);
  protected readonly loading = signal(true);
  protected readonly news = signal<PortalPost[]>([]);
  protected readonly stories = signal<PortalPost[]>([]);
  protected readonly updates = signal<PortalPost[]>([]);
  protected readonly events = signal<PortalEvent[]>([]);
  protected readonly eventPosts = signal<PortalPost[]>([]);
  protected readonly live = computed(() => this.updates().filter(p => p.liveNow));
  protected readonly visit = signal<Visit>({});
  protected readonly hasVisit = computed(() => !!(this.visit().address || this.visit().serviceTimes || this.visit().phone));
  private readonly now = signal(Date.now());
  /** The soonest event that has not started, from staff-posted events and approved activities. */
  protected readonly next = computed(() => {
    const t = this.now();
    const all = [...this.eventPosts().filter(p => p.eventAt).map(p => ({ title: p.title, at: new Date(p.eventAt!).getTime() })), ...this.events().map(e => ({ title: e.title, at: new Date(e.startAt).getTime() }))]
      .filter(e => e.at > t).sort((a, b) => a.at - b.at);
    return all[0] ?? null;
  });
  protected readonly countdown = computed(() => {
    const n = this.next();
    if (!n) return '';
    const s = Math.max(0, Math.floor((n.at - this.now()) / 1000)), d = Math.floor(s / 86400), h = Math.floor(s % 86400 / 3600), m = Math.floor(s % 3600 / 60);
    return `Starts in ${d > 0 ? d + (d === 1 ? ' day ' : ' days ') : ''}${h} h ${m} min ${s % 60} s`;
  });
  protected readonly gallery = computed(() => this.updates().filter(p => !p.liveNow));

  constructor() {
    const tick = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(tick));
    inject(EngagementApi).visit().pipe(catchError(() => of({} as Visit)), takeUntilDestroyed()).subscribe(v => this.visit.set(v));
    forkJoin({
      news: this.api.announcements().pipe(catchError(() => of([]))),
      stories: this.api.highlights().pipe(catchError(() => of([]))),
      updates: this.api.updates().pipe(catchError(() => of([]))),
      events: this.api.events().pipe(catchError(() => of([]))),
      eventPosts: this.api.eventPosts().pipe(catchError(() => of([]))),
    }).pipe(takeUntilDestroyed()).subscribe(r => {
      this.eventPosts.set(r.eventPosts); this.news.set(r.news); this.stories.set(r.stories); this.updates.set(r.updates); this.events.set(r.events); this.loading.set(false);
    });
  }
}

/** One list page for the portal: events, news, gallery, stories or departments, 10 per page. */
@Component({
  selector: 'app-portal-list',
  imports: [DatePipe, PortalPostCard, Pager, PortalSignup],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div><h2 class="text-2xl font-bold">{{ heading() }}</h2><p class="text-sm text-muted">{{ intro() }}</p></div>
      @if (loading()) { <div class="skeleton h-32 w-full"></div> }
      @else if (error()) { <p role="alert" class="text-danger">Could not load this page. Please try again later.</p> }
      @else {
        @switch (kind()) {
          @case ('events') {
            @if (page() === 0 && eventPostList().length > 0) { <div class="grid gap-4 md:grid-cols-2">@for (p of eventPostList(); track p.id) { <app-portal-post [post]="p" /> }</div> }
            <ul class="grid gap-3 md:grid-cols-2">
              @for (e of eventRows(); track e.id) {
                <li class="card flex gap-4 p-4">
                  <div class="flex h-16 w-16 shrink-0 flex-col items-center justify-center rounded-xl bg-brand text-white"><span class="text-xs uppercase">{{ e.startAt | date: 'MMM' }}</span><span class="text-xl font-bold">{{ e.startAt | date: 'd' }}</span></div>
                  <div><h3 class="font-semibold">{{ e.title }}</h3>
                    <p class="text-sm text-muted">{{ e.startAt | date: 'EEEE, h:mm a' }} – {{ e.endAt | date: 'h:mm a' }}</p>
                    @if (e.location) { <p class="text-sm">{{ e.location }}</p> }
                    <p class="text-xs text-muted">{{ e.department }} · {{ e.category }}@if (e.audience) { · {{ e.audience }} }</p>
                    <div class="mt-2"><app-portal-signup target="events" [eventId]="e.id" /></div></div>
                </li>
              } @empty { <li class="text-muted">No upcoming events.</li> }
            </ul>
          }
          @case ('departments') {
            <ul class="grid gap-3 md:grid-cols-2">
              @for (d of deptRows(); track d.id) {
                <li class="card space-y-1 p-4"><h3 class="font-semibold">{{ d.name }}</h3>
                  @if (d.purpose) { <p class="text-sm">{{ d.purpose }}</p> } @else if (d.description) { <p class="text-sm">{{ d.description }}</p> }
                  @if (d.leader) { <p class="text-xs text-muted">Led by {{ d.leader }}</p> }</li>
              } @empty { <li class="text-muted">No departments to show.</li> }
            </ul>
          }
          @default {
            <div class="grid gap-4 md:grid-cols-2">@for (p of postRows(); track p.id) { <app-portal-post [post]="p" /> } @empty { <p class="text-muted">Nothing has been posted yet.</p> }</div>
          }
        }
        <app-pager [page]="page()" [total]="total()" [noun]="noun()" (pageChange)="page.set($event)" />
      }
    </section>`,
})
export class PortalList {
  /** Route data: events, news, gallery, stories or departments. */
  readonly kind = input<'events' | 'news' | 'gallery' | 'stories' | 'departments'>('news');
  private readonly api = inject(PortalApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  private readonly events = signal<PortalEvent[]>([]);
  private readonly posts = signal<PortalPost[]>([]);
  protected readonly eventPostList = signal<PortalPost[]>([]);
  private readonly departments = signal<PortalDepartment[]>([]);

  protected readonly heading = computed(() => ({ events: 'Events', news: 'News', gallery: 'Gallery and live', stories: 'Stories', departments: 'Departments' })[this.kind()]);
  protected readonly intro = computed(() => ({
    events: 'Upcoming gatherings and programmes.', news: 'Announcements from church leadership.', gallery: 'Photos, videos, recordings and live services.',
    stories: 'Highlights and testimonies from our activities.', departments: 'Find a department to join or serve in.' })[this.kind()]);
  protected readonly noun = computed(() => ({ events: 'event', news: 'post', gallery: 'post', stories: 'story', departments: 'department' })[this.kind()]);
  protected readonly total = computed(() => this.kind() === 'events' ? this.events().length : this.kind() === 'departments' ? this.departments().length : this.posts().length);
  protected readonly eventRows = computed(() => slicePage(this.events(), this.page()));
  protected readonly deptRows = computed(() => slicePage(this.departments(), this.page()));
  protected readonly postRows = computed(() => slicePage(this.posts(), this.page()));

  constructor() {
    queueMicrotask(() => this.load());
  }

  private load(): void {
    const done = { next: () => this.loading.set(false), error: () => { this.error.set(true); this.loading.set(false); } };
    switch (this.kind()) {
      case 'events':
        this.api.eventPosts().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef)).subscribe(v => this.eventPostList.set(v));
        this.api.events().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ ...done, next: v => { this.events.set(v); done.next(); } }); break;
      case 'departments': this.api.departments().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ ...done, next: v => { this.departments.set(v); done.next(); } }); break;
      case 'stories': this.api.highlights().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ ...done, next: v => { this.posts.set(v); done.next(); } }); break;
      case 'gallery': this.api.updates().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ ...done, next: v => { this.posts.set(v); done.next(); } }); break;
      default: this.api.announcements().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ ...done, next: v => { this.posts.set(v); done.next(); } });
    }
  }
}
