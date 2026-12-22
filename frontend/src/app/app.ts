import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { DomTranslator } from './core/i18n/dom-translator';
import { RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: '<router-outlet />',
})
export class App {
  constructor() { inject(DomTranslator).start(); }
}
