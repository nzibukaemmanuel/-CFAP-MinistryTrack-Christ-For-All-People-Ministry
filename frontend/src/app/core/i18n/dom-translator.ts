import { DOCUMENT } from '@angular/common';
import { Injectable, Injector, effect, inject } from '@angular/core';
import { I18nService } from './i18n.service';
import { lookup } from './translations';

const ATTRS = ['placeholder', 'aria-label', 'title', 'alt'];

/**
 * Translates visible text in place. English stays the source of truth: each text node and attribute remembers its English
 * original, so switching language (or back to English) always starts from the original, and text that Angular re-renders is picked up again.
 */
@Injectable({ providedIn: 'root' })
export class DomTranslator {
  private readonly doc = inject(DOCUMENT);
  private readonly i18n = inject(I18nService);
  private readonly injector = inject(Injector);
  private readonly original = new WeakMap<Node, string>();
  private readonly shown = new WeakMap<Node, string>();
  private readonly attrOriginal = new WeakMap<Element, Record<string, string>>();
  private readonly attrShown = new WeakMap<Element, Record<string, string>>();
  private observer?: MutationObserver;

  start(): void {
    if (this.observer || typeof MutationObserver === 'undefined') return;
    this.observer = new MutationObserver(muts => {
      for (const m of muts) {
        if (m.type === 'characterData') this.text(m.target);
        else if (m.type === 'attributes') this.attrs(m.target as Element);
        else m.addedNodes.forEach(n => this.walk(n));
      }
    });
    this.observer.observe(this.doc.body, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ATTRS });
    effect(() => { this.i18n.lang(); this.walk(this.doc.body); }, { injector: this.injector });
  }

  private walk(node: Node): void {
    if (node.nodeType === Node.TEXT_NODE) { this.text(node); return; }
    if (node.nodeType !== Node.ELEMENT_NODE) return;
    const el = node as Element;
    if (['SCRIPT', 'STYLE', 'TEXTAREA'].includes(el.tagName)) return;
    this.attrs(el);
    el.childNodes.forEach(c => this.walk(c));
  }

  private text(node: Node): void {
    const current = node.nodeValue ?? '';
    // a value we did not set is new English text (first sight, or Angular re-rendered it): remember it as the original
    if (this.shown.get(node) !== current) this.original.set(node, current);
    const src = this.original.get(node) ?? current;
    const trimmed = src.trim();
    if (!trimmed) return;
    const hit = lookup(this.i18n.lang(), trimmed);
    const next = hit === undefined ? src : src.replace(trimmed, hit);
    if (next !== current) node.nodeValue = next;
    this.shown.set(node, next);
  }

  private attrs(el: Element): void {
    const orig = this.attrOriginal.get(el) ?? {};
    const shown = this.attrShown.get(el) ?? {};
    for (const a of ATTRS) {
      const cur = el.getAttribute(a);
      if (cur === null) continue;
      if (shown[a] !== cur) orig[a] = cur;
      const src = orig[a] ?? cur;
      const hit = lookup(this.i18n.lang(), src.trim());
      const next = hit ?? src;
      if (next !== cur) el.setAttribute(a, next);
      shown[a] = next;
    }
    this.attrOriginal.set(el, orig);
    this.attrShown.set(el, shown);
  }
}
