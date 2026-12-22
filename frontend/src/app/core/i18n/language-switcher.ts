import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { I18nService } from './i18n.service';

@Component({
  selector: 'app-language-switcher',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <label class="sr-only" for="lang-select">Language</label>
    <select id="lang-select" class="input w-auto py-1 text-sm" (change)="i18n.set($any($event.target).value)">
      @for (l of i18n.languages; track l.code) { <option [value]="l.code" [selected]="l.code === i18n.lang()">{{ l.name }}</option> }
    </select>`,
})
export class LanguageSwitcher {
  protected readonly i18n = inject(I18nService);
}
