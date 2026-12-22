import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Subject, catchError, debounceTime, distinctUntilChanged, merge, of, startWith, switchMap, tap } from 'rxjs';
import { PageResponse } from '../../core/models/api.models';
import { Pager } from '../../shared/components/pager';
import { EngagementApi, SermonFacets } from './engagement.api';
import { PortalPost } from './portal.api';
import { PortalPostCard } from './portal-post';

/** The sermon archive: every published sermon, by series, speaker, year or words. */
@Component({
  selector: 'app-portal-sermons',
  imports: [ReactiveFormsModule, PortalPostCard, Pager],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div><h2 class="text-2xl font-bold">Sermons</h2><p class="text-sm text-muted">Listen to or read past sermons. Browse by series, speaker or year.</p></div>
      <form class="card flex flex-wrap items-end gap-3 p-4" role="search" (submit)="$event.preventDefault()">
        <div class="field min-w-56 flex-1"><label for="sm-q">Search</label><input id="sm-q" type="search" class="input" [formControl]="q" maxlength="100" placeholder="Words in a title or notes" /></div>
        <div class="field"><label for="sm-series">Series</label>
          <select id="sm-series" class="input" [formControl]="series"><option value="">Any series</option>@for (s of facets().series; track s) { <option [value]="s">{{ s }}</option> }</select></div>
        <div class="field"><label for="sm-speaker">Speaker</label>
          <select id="sm-speaker" class="input" [formControl]="speaker"><option value="">Any speaker</option>@for (s of facets().speakers; track s) { <option [value]="s">{{ s }}</option> }</select></div>
        <div class="field"><label for="sm-year">Year</label>
          <select id="sm-year" class="input" [formControl]="year"><option value="">Any year</option>@for (y of facets().years; track y) { <option [value]="y">{{ y }}</option> }</select></div>
      </form>
      @if (error()) { <p role="alert" class="text-danger">Could not load sermons right now. Please try again later.</p> }
      @else if (loading() && !result()) { <div class="skeleton h-32 w-full"></div> }
      @else {
        <div class="grid gap-4 md:grid-cols-2" [class.opacity-60]="loading()">
          @for (p of result()?.items ?? []; track p.id) { <app-portal-post [post]="p" /> }
          @empty { <p class="text-muted md:col-span-2">No sermons match your search.</p> }
        </div>
        <app-pager [page]="page()" [total]="result()?.totalItems ?? 0" noun="sermon" (pageChange)="go($event)" />
      }
    </section>`,
})
export class PortalSermons {
  private readonly api = inject(EngagementApi);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly q = new FormControl('', { nonNullable: true });
  protected readonly series = new FormControl('', { nonNullable: true });
  protected readonly speaker = new FormControl('', { nonNullable: true });
  protected readonly year = new FormControl('', { nonNullable: true });
  protected readonly facets = signal<SermonFacets>({ series: [], speakers: [], years: [] });
  protected readonly result = signal<PageResponse<PortalPost> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  private readonly pageChanges = new Subject<number>();

  constructor() {
    this.api.sermonFacets().pipe(catchError(() => of({ series: [], speakers: [], years: [] })), takeUntilDestroyed(this.destroyRef)).subscribe(v => this.facets.set(v));
    merge(
      this.q.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), tap(() => this.page.set(0))),
      merge(this.series.valueChanges, this.speaker.valueChanges, this.year.valueChanges).pipe(tap(() => this.page.set(0))),
      this.pageChanges.pipe(tap(p => this.page.set(p))),
    ).pipe(
      startWith(null),
      tap(() => { this.loading.set(true); this.error.set(false); }),
      switchMap(() => this.api.sermons({ series: this.series.value, speaker: this.speaker.value, year: this.year.value ? Number(this.year.value) : null, q: this.q.value }, this.page(), 10)
        .pipe(catchError(() => { this.error.set(true); return of(null); }))),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(r => { if (r) this.result.set(r); this.loading.set(false); });
  }

  protected go(page: number): void { this.pageChanges.next(page); }
}
