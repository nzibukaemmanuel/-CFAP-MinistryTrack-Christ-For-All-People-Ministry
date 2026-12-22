import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '../../core/auth/auth.service';
import { ExportMenu } from './export-menu';
import { ExportService } from './export.service';

describe('ExportService', () => {
  it('requests the chosen format and department as a blob', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const svc = TestBed.inject(ExportService);
    const http = TestBed.inject(HttpTestingController);
    const save = vi.spyOn(svc as unknown as { save: () => void }, 'save').mockImplementation(() => undefined);
    svc.download('finance', 'xlsx', 'm1').subscribe();
    const req = http.expectOne(r => r.url === '/api/v1/exports/finance');
    expect(req.request.params.get('format')).toBe('xlsx');
    expect(req.request.params.get('ministryId')).toBe('m1');
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['x']));
    expect(save).toHaveBeenCalledOnce();
    http.verify();
  });
});

function render(can: boolean): HTMLElement {
  TestBed.resetTestingModule();
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { hasPermission: () => can } }] });
  const f = TestBed.createComponent(ExportMenu);
  f.componentRef.setInput('dataset', 'activities');
  f.detectChanges();
  return f.nativeElement as HTMLElement;
}

describe('ExportMenu', () => {
  it('offers CSV, Excel and PDF to people with the export permission', () => {
    expect([...render(true).querySelectorAll('button')].map(b => b.textContent!.trim())).toEqual(['CSV', 'Excel', 'PDF']);
  });
  it('renders nothing without the export permission', () => {
    expect(render(false).querySelectorAll('button').length).toBe(0);
  });
});
