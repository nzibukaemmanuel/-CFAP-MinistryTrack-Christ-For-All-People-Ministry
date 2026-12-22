import { DOCUMENT } from '@angular/common';
import { Injectable, effect, inject, signal } from '@angular/core';
import { LANGUAGES, LangCode, lookup } from './translations';

const KEY = 'cfap.lang';

/**
 * Interface language (English, Kinyarwanda, French, Kiswahili, Luganda). The choice is remembered in this browser.
 * Text is translated in place by DomTranslator, so every screen follows the choice and anything without a translation stays English.
 */
@Injectable({ providedIn: 'root' })
export class I18nService {
  private readonly doc = inject(DOCUMENT);
  readonly languages = LANGUAGES;
  readonly lang = signal<LangCode>(this.initial());

  constructor() {
    effect(() => {
      const l = this.lang();
      this.doc.documentElement.lang = l;
      try { localStorage.setItem(KEY, l); } catch { /* storage unavailable: the choice lasts for this visit only */ }
    });
  }

  set(code: string): void {
    if (LANGUAGES.some(l => l.code === code)) this.lang.set(code as LangCode);
  }

  t(text: string): string { return lookup(this.lang(), text) ?? text; }

  private initial(): LangCode {
    try {
      const saved = localStorage.getItem(KEY);
      if (saved && LANGUAGES.some(l => l.code === saved)) return saved as LangCode;
    } catch { /* ignore */ }
    return 'en';
  }
}
