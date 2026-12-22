import { TestBed } from '@angular/core/testing';
import { DomTranslator } from './dom-translator';
import { I18nService } from './i18n.service';
import { LANGUAGES, lookup } from './translations';

describe('translations', () => {
  it('has an entry for every non-English language and keeps unknown text in English', () => {
    for (const l of LANGUAGES.filter(x => x.code !== 'en')) {
      expect(lookup(l.code, 'Sign in')).toBeTruthy();
      expect(lookup(l.code, 'Not a real UI string')).toBeUndefined();
    }
    expect(lookup('en', 'Sign in')).toBeUndefined();
    expect(lookup('fr', 'Departments')).toBe('Départements');
  });
});

describe('DomTranslator', () => {
  beforeEach(() => { localStorage.removeItem('cfap.lang'); });

  it('translates text and attributes in place, follows re-renders and restores English', async () => {
    const host = document.createElement('div');
    host.innerHTML = '<button id="b">Save</button><input id="i" placeholder="Search"><p id="p">Unknown sentence</p>';
    document.body.appendChild(host);
    const i18n = TestBed.inject(I18nService);
    const tr = TestBed.inject(DomTranslator);
    tr.start();
    const flush = () => new Promise<void>(r => setTimeout(r, 0));

    i18n.set('fr');
    TestBed.tick();
    await flush();
    expect(host.querySelector('#b')!.textContent).toBe('Enregistrer');
    expect(host.querySelector('#i')!.getAttribute('placeholder')).toBe('Rechercher');
    expect(host.querySelector('#p')!.textContent).toBe('Unknown sentence');

    host.querySelector('#b')!.firstChild!.nodeValue = 'Cancel'; // Angular re-rendering new English text
    await flush();
    expect(host.querySelector('#b')!.textContent).toBe('Annuler');

    i18n.set('en');
    TestBed.tick();
    await flush();
    expect(host.querySelector('#b')!.textContent).toBe('Cancel');
    expect(host.querySelector('#i')!.getAttribute('placeholder')).toBe('Search');
    host.remove();
  });
});
