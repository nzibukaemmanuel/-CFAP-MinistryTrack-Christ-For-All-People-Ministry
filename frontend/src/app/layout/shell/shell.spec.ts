import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { Shell } from './shell';

describe('Shell', () => {
  it('renders header, navigation landmark, main and footer', async () => {
    TestBed.configureTestingModule({ imports: [Shell], providers: [provideRouter([]), provideHttpClient()] });
    const fixture = TestBed.createComponent(Shell);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('nav[aria-label="Main navigation"]')).toBeTruthy();
    expect(el.querySelector('main#main')).toBeTruthy();
    expect(el.querySelector('footer')?.textContent).toContain('CFAP');
  });
});
