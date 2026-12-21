import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BrandingService, DEFAULT_BRANDING } from './branding.service';

describe('BrandingService', () => {
  let service: BrandingService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(BrandingService);
    http = TestBed.inject(HttpTestingController);
  });

  it('applies branding returned by the API as state and CSS variables', () => {
    service.load().subscribe();
    http.expectOne('/api/v1/public/branding').flush({
      success: true, timestamp: '',
      data: { ...DEFAULT_BRANDING, churchAbbreviation: 'XYZ', primaryColor: '#112233' },
    });
    expect(service.abbreviation()).toBe('XYZ');
    expect(document.documentElement.style.getPropertyValue('--color-brand')).toBe('#112233');
  });

  it('ignores invalid colour values', () => {
    document.documentElement.style.removeProperty('--color-accent');
    service.apply({ ...DEFAULT_BRANDING, accentColor: 'red;} body{display:none' });
    expect(document.documentElement.style.getPropertyValue('--color-accent')).toBe('');
  });

  it('falls back to defaults when the API is unreachable', () => {
    let result = null as unknown;
    service.load().subscribe(b => (result = b));
    http.expectOne('/api/v1/public/branding').error(new ProgressEvent('error'));
    expect(result).toEqual(DEFAULT_BRANDING);
  });
});
