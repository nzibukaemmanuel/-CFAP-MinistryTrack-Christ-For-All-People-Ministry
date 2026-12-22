import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Subject, catchError, debounceTime, distinctUntilChanged, merge, of, startWith, switchMap, tap } from 'rxjs';
import { PageResponse } from '../../core/models/api.models';
import { Pager } from '../../shared/components/pager';
import { PortalApi, PortalPost } from './portal.api';
import { PortalPostCard } from './portal-post';

const KINDS: { value: string; label: string }[] = [
  { value: '', label: 'Everything' }, { value: 'ANNOUNCEMENT', label: 'News' }, { value: 'EVENT', label: 'Events' },
  { value: 'HIGHLIGHT', label: 'Stories' }, { value: 'UPDATE', label: 'Updates' }, { value: 'LIVE', label: 'Live' }, { value: 'SERMON', label: 'Sermons' },
];

/** The archive: search every published post, old ones included, by words, type and year. */
@Component({
  selector: 'app-portal-search',
  imports: [ReactiveFormsModule, PortalPostCard, Pager],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div><h2 class="text-2xl font-bold">Search and archive</h2><p class="text-sm text-muted">Find any news, event, story or update we have ever posted.</p></div>
      <form class="card flex flex-wrap items-end gap-3 p-4" role="search" (submit)="$event.preventDefault()">
        <div class="field min-w-56 flex-1"><label for="ps-q">Search</label><input id="ps-q" type="search" class="input" [formControl]="q" maxlength="100" placeholder="Words in a title or text" /></div>
        <div class="field"><label for="ps-kind">Type</label>
          <select id="ps-kind" class="input" [formControl]="kind">@for (k of kinds; track k.value) { <option [value]="k.value">{{ k.label }}</option> }</select></div>
        <div class="field"><label for="ps-year">Year</label>
          <select id="ps-year" class="input" [formControl]="year"><option value="">Any year</option>@for (y of years(); track y) { <option [value]="y">{{ y }}</option> }</select></div>
      </form>
      @if (error()) { <p role="alert" class="text-danger">Could not search right now. Please try again later.</p> }
      @else if (loading() && !result()) { <div class="skeleton h-32 w-full"></div> }
      @else {
        <div class="grid gap-4 md:grid-cols-2" [class.opacity-60]="loading()">
          @for (p of result()?.items ?? []; track p.id) { <app-portal-post [post]="p" /> }
          @empty { <p class="text-muted md:col-span-2">Nothing matches your search.</p> }
        </div>
        <app-pager [page]="page()" [total]="result()?.totalItems ?? 0" [noun]="'post'" (pageChange)="go($event)" />
      }
    </section>`,
})
export class PortalSearch {
  private readonly api = inject(PortalApi);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly kinds = KINDS;
  protected readonly q = new FormControl('', { nonNullable: true });
  protected readonly kind = new FormControl('', { nonNullable: true });
  protected readonly year = new FormControl('', { nonNullable: true });
  protected readonly years = signal<number[]>([]);
  protected readonly result = signal<PageResponse<PortalPost> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly page = signal(0);
  private readonly pageChanges = new Subject<number>();

  constructor() {
    this.api.searchYears().pipe(catchError(() => of([])), takeUntilDestroyed(this.destroyRef)).subscribe(v => this.years.set(v));
    // typing waits for a pause; a filter or page change searches straight away; a new search cancels the previous one
    merge(
      this.q.valueChanges.pipe(debounceTime(300), distinctUntilChanged(), tap(() => this.page.set(0))),
      merge(this.kind.valueChanges, this.year.valueChanges).pipe(tap(() => this.page.set(0))),
      this.pageChanges.pipe(tap(p => this.page.set(p))),
    ).pipe(
      startWith(null),
      tap(() => { this.loading.set(true); this.error.set(false); }),
      switchMap(() => this.api.search(this.q.value, this.kind.value, this.year.value ? Number(this.year.value) : null, this.page(), 10).pipe(
        catchError(() => { this.error.set(true); return of(null); }))),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(r => { if (r) this.result.set(r); this.loading.set(false); });
  }

  protected go(page: number): void { this.pageChanges.next(page); }
}
