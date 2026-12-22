import { Overlay, OverlayRef } from '@angular/cdk/overlay';
import { ComponentPortal } from '@angular/cdk/portal';
import { DOCUMENT } from '@angular/common';
import { Injectable, Injector, inject } from '@angular/core';
import { SelectOption, SelectPanel } from './select-panel';

const CHEVRON = '<svg class="h-4 w-4 shrink-0 text-muted" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>';
const HIDDEN = 'select-native-hidden';
const valueDescriptor = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value')!;
const indexDescriptor = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'selectedIndex')!;

/**
 * Gives every drop-down in the app one consistent, professional look. The native <select> stays in place as the source of truth
 * (so forms, validation and tests keep working unchanged) but is hidden; a styled button opens a custom list instead.
 */
@Injectable({ providedIn: 'root' })
export class SelectEnhancer {
  private readonly doc = inject(DOCUMENT);
  private readonly overlay = inject(Overlay);
  private readonly injector = inject(Injector);
  private readonly done = new WeakMap<HTMLSelectElement, () => void>();
  private observer?: MutationObserver;

  start(): void {
    if (this.observer || typeof MutationObserver === 'undefined') return;
    const scan = (root: ParentNode) => root.querySelectorAll<HTMLSelectElement>('select:not([multiple])').forEach(s => this.enhance(s));
    scan(this.doc.body);
    this.observer = new MutationObserver(muts => {
      for (const m of muts) {
        m.addedNodes.forEach(n => {
          if (n.nodeType !== Node.ELEMENT_NODE) return;
          const el = n as Element;
          if (el instanceof HTMLSelectElement) this.enhance(el); else scan(el);
        });
        m.removedNodes.forEach(n => {
          if (n.nodeType !== Node.ELEMENT_NODE) return;
          const el = n as Element;
          const selects = el instanceof HTMLSelectElement ? [el] : Array.from(el.querySelectorAll('select'));
          selects.forEach(s => { if (!s.isConnected) { this.done.get(s)?.(); this.done.delete(s); } });
        });
      }
    });
    this.observer.observe(this.doc.body, { childList: true, subtree: true });
  }

  private enhance(select: HTMLSelectElement): void {
    if (this.done.has(select) || select.multiple || select.hasAttribute('data-native') || !select.parentNode) return;
    const doc = this.doc;
    const trigger = doc.createElement('button');
    trigger.type = 'button';
    trigger.setAttribute('aria-haspopup', 'listbox');
    trigger.setAttribute('aria-expanded', 'false');
    const text = doc.createElement('span');
    text.className = 'truncate';
    trigger.append(text);
    trigger.insertAdjacentHTML('beforeend', CHEVRON);

    // the label points at the select's id: hand the id to the visible control so clicking the label focuses it
    const id = select.id;
    if (id) { select.removeAttribute('id'); trigger.id = id; }
    select.parentNode.insertBefore(trigger, select.nextSibling);
    select.classList.add(HIDDEN);
    select.tabIndex = -1;
    select.setAttribute('aria-hidden', 'true');

    let ref: OverlayRef | null = null;
    const close = (focus = true) => {
      ref?.dispose(); ref = null;
      trigger.setAttribute('aria-expanded', 'false');
      if (focus) trigger.focus();
    };

    const options = (): SelectOption[] => Array.from(select.options).map(o => ({
      value: o.value, label: o.text.trim(), disabled: o.disabled, selected: o.selected }));

    const sync = () => {
      const chosen = select.selectedOptions[0] ?? select.options[select.selectedIndex];
      text.textContent = chosen ? chosen.text.trim() : '';
      trigger.disabled = select.disabled;
      const classes = Array.from(select.classList).filter(c => c !== HIDDEN);
      trigger.className = ['select-trigger', ...classes].join(' ');
      const label = select.getAttribute('aria-label');
      if (label) trigger.setAttribute('aria-label', label); else trigger.removeAttribute('aria-label');
      if (select.getAttribute('aria-invalid')) trigger.setAttribute('aria-invalid', select.getAttribute('aria-invalid')!);
      else trigger.removeAttribute('aria-invalid');
    };

    // Angular writes form values through the value/selectedIndex properties, which raise no events: watch them
    Object.defineProperty(select, 'value', { configurable: true, get() { return valueDescriptor.get!.call(select); }, set(v: string) { valueDescriptor.set!.call(select, v); sync(); } });
    Object.defineProperty(select, 'selectedIndex', { configurable: true, get() { return indexDescriptor.get!.call(select); }, set(v: number) { indexDescriptor.set!.call(select, v); sync(); } });
    const mo = new MutationObserver(() => sync());
    mo.observe(select, { childList: true, subtree: true, characterData: true, attributes: true });
    select.addEventListener('change', sync);

    const open = () => {
      if (ref || select.disabled) return;
      const labelText = select.getAttribute('aria-label') || doc.querySelector(`label[for="${trigger.id}"]`)?.textContent?.trim() || '';
      ref = this.overlay.create({
        positionStrategy: this.overlay.position().flexibleConnectedTo(trigger).withPositions([
          { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 4 },
          { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -4 },
        ]).withFlexibleDimensions(false).withPush(false),
        scrollStrategy: this.overlay.scrollStrategies.reposition(),
        hasBackdrop: true, backdropClass: 'cdk-overlay-transparent-backdrop',
      });
      const panel = ref.attach(new ComponentPortal(SelectPanel, null, this.injector)).instance;
      panel.setOptions(options(), labelText, trigger.getBoundingClientRect().width);
      panel.onPick = value => {
        valueDescriptor.set!.call(select, value);
        sync();
        select.dispatchEvent(new Event('change', { bubbles: true }));
        close();
      };
      panel.onClose = () => close();
      ref.backdropClick().subscribe(() => close(false));
      ref.keydownEvents().subscribe(e => { if (e.key === 'Escape') { e.preventDefault(); close(); } });
      trigger.setAttribute('aria-expanded', 'true');
    };
    trigger.addEventListener('click', open);
    trigger.addEventListener('keydown', e => {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); open(); }
    });

    sync();
    this.done.set(select, () => { close(false); mo.disconnect(); select.removeEventListener('change', sync); trigger.remove(); });
  }
}
