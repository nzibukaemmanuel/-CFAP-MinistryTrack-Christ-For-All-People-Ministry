import { ChangeDetectionStrategy, Component, ElementRef, afterNextRender, computed, inject, signal } from '@angular/core';

export interface SelectOption { value: string; label: string; disabled: boolean; selected: boolean; }

/** The list that opens under a dropdown: highlighted current choice, keyboard navigation and, for long lists, a search box. */
@Component({
  selector: 'app-select-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(keydown)': 'keydown($event)' },
  template: `
    <div class="overflow-hidden rounded-xl border border-line bg-surface shadow-xl ring-1 ring-black/5" [style.min-width.px]="width">
      @if (searchable) {
        <div class="border-b border-line p-2">
          <input #search type="search" class="input py-1.5 text-sm" placeholder="Search" aria-label="Search options"
                 [value]="query()" (input)="query.set($any($event.target).value); active.set(0)" />
        </div>
      }
      <ul #list role="listbox" tabindex="0" class="max-h-64 overflow-auto py-1.5 outline-none" [attr.aria-label]="label">
        @for (o of filtered(); track o.value; let i = $index) {
          <li role="option" [attr.aria-selected]="o.selected" [attr.aria-disabled]="o.disabled || null" [attr.data-index]="i"
              class="mx-1.5 flex cursor-pointer items-center justify-between gap-3 rounded-lg px-3 py-2 text-sm"
              [class.opt-active]="i === active()" [class.font-semibold]="o.selected" [class.opacity-50]="o.disabled"
              [class.cursor-not-allowed]="o.disabled" (click)="pick(o)" (mousemove)="active.set(i)">
            <span class="truncate">{{ o.label }}</span>
            @if (o.selected) {
              <svg class="h-4 w-4 shrink-0 text-accent" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>
            }
          </li>
        } @empty {
          <li class="px-4 py-3 text-sm text-muted">No matches</li>
        }
      </ul>
    </div>`,
})
export class SelectPanel {
  options: SelectOption[] = [];
  label = '';
  width = 0;
  onPick: (value: string) => void = () => undefined;
  onClose: () => void = () => undefined;

  protected readonly query = signal('');
  protected readonly active = signal(0);
  private readonly all = signal<SelectOption[]>([]);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected get searchable(): boolean { return this.options.length > 8; }
  protected readonly filtered = computed(() => {
    const q = this.query().trim().toLowerCase();
    return q ? this.all().filter(o => o.label.toLowerCase().includes(q)) : this.all();
  });

  constructor() {
    afterNextRender(() => {
      const i = this.filtered().findIndex(o => o.selected);
      this.active.set(Math.max(0, i));
      const el = this.host.nativeElement;
      (el.querySelector<HTMLElement>('input[type=search]') ?? el.querySelector<HTMLElement>('ul'))?.focus();
      this.scrollToActive();
    });
  }

  /** Called by the opener once options are known (before first render). */
  setOptions(options: SelectOption[], label: string, width: number): void {
    this.options = options; this.label = label; this.width = width;
    this.all.set(options);
  }

  protected pick(o: SelectOption): void {
    if (o.disabled) return;
    this.onPick(o.value);
  }

  protected keydown(e: KeyboardEvent): void {
    const list = this.filtered();
    const move = (delta: number) => {
      if (list.length === 0) return;
      let i = this.active();
      for (let n = 0; n < list.length; n++) { i = (i + delta + list.length) % list.length; if (!list[i].disabled) break; }
      this.active.set(i);
      this.scrollToActive();
    };
    switch (e.key) {
      case 'ArrowDown': e.preventDefault(); move(1); break;
      case 'ArrowUp': e.preventDefault(); move(-1); break;
      case 'Home': if (!this.searchable) { e.preventDefault(); this.active.set(0); this.scrollToActive(); } break;
      case 'End': if (!this.searchable) { e.preventDefault(); this.active.set(Math.max(0, list.length - 1)); this.scrollToActive(); } break;
      case 'Enter': { e.preventDefault(); const o = list[this.active()]; if (o) this.pick(o); break; }
      case 'Escape': case 'Tab': e.preventDefault(); this.onClose(); break;
      default:
        // type-ahead on short lists
        if (!this.searchable && e.key.length === 1 && !e.ctrlKey && !e.metaKey) {
          const i = list.findIndex(o => o.label.toLowerCase().startsWith(e.key.toLowerCase()));
          if (i >= 0) { this.active.set(i); this.scrollToActive(); }
        }
    }
  }

  private scrollToActive(): void {
    queueMicrotask(() => this.host.nativeElement.querySelector(`[data-index="${this.active()}"]`)?.scrollIntoView({ block: 'nearest' }));
  }
}
