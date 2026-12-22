import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition } from '@angular/cdk/overlay';
import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, signal } from '@angular/core';

export interface RowAction {
  label: string;
  run: () => void;
  danger?: boolean;
  disabled?: boolean;
  /** Left out of the menu entirely (for actions the person is not allowed to use). */
  hidden?: boolean;
}

let nextId = 0;

/** The kebab (three dots) menu used for the actions of a table row. Renders nothing when no action is available. */
@Component({
  selector: 'app-row-actions',
  imports: [CdkConnectedOverlay, CdkOverlayOrigin],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (visible().length > 0) {
      <button type="button" cdkOverlayOrigin #origin="cdkOverlayOrigin" (click)="toggle()"
              class="inline-flex h-9 w-9 items-center justify-center rounded-lg text-muted hover:bg-brand/10 hover:text-ink aria-expanded:bg-brand/10 aria-expanded:text-ink"
              aria-haspopup="menu" [attr.aria-expanded]="open()" [attr.aria-controls]="open() ? id : null" [attr.aria-label]="label()">
        <svg class="h-5 w-5" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><circle cx="12" cy="5" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="12" cy="19" r="1.8"/></svg>
      </button>
      <ng-template cdkConnectedOverlay [cdkConnectedOverlayOrigin]="origin" [cdkConnectedOverlayOpen]="open()"
                   [cdkConnectedOverlayPositions]="positions" cdkConnectedOverlayHasBackdrop
                   cdkConnectedOverlayBackdropClass="cdk-overlay-transparent-backdrop"
                   (backdropClick)="close()" (detach)="close(false)" (attach)="focusFirst()" (overlayKeydown)="keydown($event)">
        <div [id]="id" role="menu" [attr.aria-label]="label()"
             class="min-w-48 overflow-hidden rounded-xl border border-line bg-surface py-1.5 shadow-xl ring-1 ring-black/5">
          @for (a of visible(); track a.label) {
            <button type="button" role="menuitem" [disabled]="a.disabled" (click)="choose(a)"
                    class="flex w-full items-center gap-2 px-4 py-2 text-left text-sm outline-none transition-colors hover:bg-brand/8 focus:bg-brand/10 disabled:cursor-not-allowed disabled:opacity-50"
                    [class.text-danger]="a.danger">{{ a.label }}</button>
          }
        </div>
      </ng-template>
    }`,
})
export class RowActions {
  readonly items = input.required<RowAction[]>();
  /** Accessible name, e.g. "Actions for Joy Ineza". */
  readonly label = input('Actions');

  protected readonly id = `row-actions-${nextId++}`;
  protected readonly open = signal(false);
  protected readonly visible = computed(() => this.items().filter(a => !a.hidden));
  protected readonly positions: ConnectedPosition[] = [
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 4 },
    { originX: 'end', originY: 'top', overlayX: 'end', overlayY: 'bottom', offsetY: -4 },
  ];
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected toggle(): void { this.open.update(v => !v); }

  protected close(returnFocus = true): void {
    if (!this.open()) return;
    this.open.set(false);
    if (returnFocus) this.host.nativeElement.querySelector('button')?.focus();
  }

  protected choose(a: RowAction): void {
    if (a.disabled) return;
    this.close();
    a.run();
  }

  protected focusFirst(): void {
    setTimeout(() => document.getElementById(this.id)?.querySelector<HTMLElement>('[role=menuitem]:not(:disabled)')?.focus());
  }

  protected keydown(e: KeyboardEvent): void {
    if (e.key === 'Escape' || e.key === 'Tab') { e.preventDefault(); this.close(); return; }
    const items = Array.from(document.getElementById(this.id)?.querySelectorAll<HTMLElement>('[role=menuitem]:not(:disabled)') ?? []);
    if (items.length === 0) return;
    const i = items.indexOf(document.activeElement as HTMLElement);
    let next = -1;
    if (e.key === 'ArrowDown') next = (i + 1) % items.length;
    else if (e.key === 'ArrowUp') next = (i - 1 + items.length) % items.length;
    else if (e.key === 'Home') next = 0;
    else if (e.key === 'End') next = items.length - 1;
    if (next >= 0) { e.preventDefault(); items[next].focus(); }
  }
}
