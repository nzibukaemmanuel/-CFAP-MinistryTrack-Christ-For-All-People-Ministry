import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ToastService } from '../../core/services/toast.service';
import { ActivityDocumentsPanel } from './activity-documents';

const doc = { id: 'd1', fileName: 'plan.pdf', contentType: 'application/pdf', sizeBytes: 2048, kind: 'SUPPORTING', uploadedBy: 'Ada L', uploadedAt: '2026-01-01T00:00:00Z', canRemove: true };

function setup(canUpload: boolean) {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), { provide: ToastService, useValue: { success: () => undefined, error: () => undefined } }] });
  const f = TestBed.createComponent(ActivityDocumentsPanel);
  f.componentRef.setInput('basePath', '/api/v1/activities/a1/documents');
  f.componentRef.setInput('canUpload', canUpload);
  f.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne('/api/v1/activities/a1/documents').flush({ success: true, data: [doc], timestamp: '' });
  f.detectChanges();
  return { f, http, el: f.nativeElement as HTMLElement };
}

describe('ActivityDocumentsPanel', () => {
  it('lists documents and offers upload only to those allowed', () => {
    const a = setup(true);
    expect(a.el.textContent).toContain('plan.pdf');
    expect(a.el.querySelector('input[type=file]')).not.toBeNull();
    TestBed.resetTestingModule();
    const b = setup(false);
    expect(b.el.querySelector('input[type=file]')).toBeNull();
  });

  it('requires a reason before removing a document', () => {
    const { f, http, el } = setup(true);
    (Array.from(el.querySelectorAll('button')).find(x => x.textContent?.trim() === 'Remove') as HTMLButtonElement).click();
    f.detectChanges();
    const input = el.querySelector('input[placeholder=Reason]') as HTMLInputElement;
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectNone(r => r.url.endsWith('/remove'));
    input.value = 'Wrong file';
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/activities/a1/documents/d1/remove');
    expect(req.request.body).toEqual({ reason: 'Wrong file' });
  });
});
