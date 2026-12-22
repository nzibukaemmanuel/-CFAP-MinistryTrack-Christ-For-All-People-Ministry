import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { FeedbackPage } from './feedback-page';

function setup(perms: string[]) {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(),
    { provide: AuthService, useValue: { hasPermission: (p: string) => perms.includes(p) } },
    { provide: ToastService, useValue: { success: () => undefined, error: () => undefined } }] });
  const f = TestBed.createComponent(FeedbackPage);
  f.detectChanges();
  return { f, http: TestBed.inject(HttpTestingController), el: f.nativeElement as HTMLElement };
}

describe('FeedbackPage', () => {
  it('lets anyone send feedback but only shows the inbox to viewers', () => {
    const a = setup([]);
    expect(a.el.textContent).toContain('Send feedback');
    expect(a.el.textContent).not.toContain('Inbox');
    a.http.expectNone('/api/v1/feedback?page=0&size=50&status=NEW');
    TestBed.resetTestingModule();
    const b = setup(['FEEDBACK_VIEW']);
    b.http.expectOne(r => r.url === '/api/v1/feedback' && r.method === 'GET').flush({ success: true, data: { items: [], page: 0, size: 50, totalItems: 0, totalPages: 0 }, timestamp: '' });
    b.f.detectChanges();
    expect(b.el.textContent).toContain('Inbox');
  });

  it('does not send an empty message and sends the anonymous flag when ticked', () => {
    const { f, http, el } = setup([]);
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/feedback');
    const input = (id: string) => el.querySelector('#' + id) as HTMLInputElement;
    input('fb-sub').value = 'More chairs'; input('fb-sub').dispatchEvent(new Event('input'));
    input('fb-msg').value = 'Please add chairs'; input('fb-msg').dispatchEvent(new Event('input'));
    (el.querySelector('input[type=checkbox]') as HTMLInputElement).click();
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/feedback');
    expect(req.request.body).toEqual({ category: 'SUGGESTION', subject: 'More chairs', message: 'Please add chairs', anonymous: true });
  });
});
