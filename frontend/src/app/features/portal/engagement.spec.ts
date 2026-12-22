import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Register } from '../auth/register';
import { PortalPrayer } from './portal-prayer';
import { PortalSignup } from './portal-signup';

const ok = (data: unknown) => ({ success: true, data, timestamp: '' });

function setup<T>(type: new () => T, inputs: Record<string, unknown> = {}): { f: ComponentFixture<T>; http: HttpTestingController; el: HTMLElement } {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
  const f = TestBed.createComponent(type);
  for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v);
  f.detectChanges();
  return { f, http: TestBed.inject(HttpTestingController), el: f.nativeElement as HTMLElement };
}

function type(el: HTMLElement, selector: string, value: string): void {
  const input = el.querySelector(selector) as HTMLInputElement;
  input.value = value;
  input.dispatchEvent(new Event('input'));
}

describe('PortalSignup', () => {
  it('sends name, contact, guests and the answered sum, then thanks the visitor and shows the new count', () => {
    const { f, http, el } = setup(PortalSignup, { target: 'event-posts', eventId: 'e1' });
    http.expectOne('/api/v1/public/portal/signup-counts').flush(ok({ e1: 3 }));
    f.detectChanges();
    expect(el.textContent).toContain('3 people have said they are coming');
    (el.querySelector('button') as HTMLButtonElement).click();
    f.detectChanges();
    http.expectOne('/api/v1/public/challenge').flush(ok({ question: 'What is 4 + 5?', token: 'tok' }));
    f.detectChanges();
    expect(el.textContent).toContain('What is 4 + 5?');

    // submitting without agreeing sends nothing
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/public/portal/event-posts/e1/signup');

    type(el, 'input[formControlName="name"]', ' Alice ');
    type(el, 'input[formControlName="contact"]', 'alice@example.org');
    const boxes = el.querySelectorAll<HTMLInputElement>('input[type="checkbox"]');
    boxes[0].click();
    type(el, 'input[inputmode="numeric"]', '9');
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/public/portal/event-posts/e1/signup');
    expect(req.request.body).toMatchObject({ name: 'Alice', contact: 'alice@example.org', guests: 1, consent: true, challengeToken: 'tok', challengeAnswer: '9', website: '' });
    req.flush(ok({ people: 4, guests: 6 }));
    f.detectChanges();
    expect(el.textContent).toContain('Thank you');
    expect(el.textContent).toContain('4 people have said they are coming');
  });

  it('shows an error and asks for a new sum when the answer was wrong', () => {
    const { f, http, el } = setup(PortalSignup, { target: 'events', eventId: 'a1' });
    http.expectOne('/api/v1/public/portal/signup-counts').flush(ok({}));
    (el.querySelector('button') as HTMLButtonElement).click();
    f.detectChanges();
    http.expectOne('/api/v1/public/challenge').flush(ok({ question: 'What is 2 + 2?', token: 't1' }));
    f.detectChanges();
    type(el, 'input[formControlName="name"]', 'Bob');
    type(el, 'input[formControlName="contact"]', '+250788123456');
    el.querySelectorAll<HTMLInputElement>('input[type="checkbox"]')[0].click();
    type(el, 'input[inputmode="numeric"]', '5');
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/public/portal/events/a1/signup').flush({ success: false, status: 400, code: 'CHALLENGE_FAILED', message: 'The answer to the sum was not right.', fieldErrors: [] }, { status: 400, statusText: 'Bad Request' });
    f.detectChanges();
    expect(el.querySelector('[role="alert"]')).not.toBeNull();
    http.expectOne('/api/v1/public/challenge').flush(ok({ question: 'What is 3 + 3?', token: 't2' }));
  });
});

describe('PortalPrayer', () => {
  it('needs the request and the consent box, and works without a name or contact', () => {
    const { f, http, el } = setup(PortalPrayer);
    http.expectOne('/api/v1/public/challenge').flush(ok({ question: 'What is 2 + 3?', token: 'tk' }));
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    f.detectChanges();
    http.expectNone('/api/v1/public/portal/prayer');
    expect(el.textContent).toContain('Please write your request');

    (el.querySelector('textarea') as HTMLTextAreaElement).value = 'Pray for my family';
    (el.querySelector('textarea') as HTMLTextAreaElement).dispatchEvent(new Event('input'));
    el.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click();
    type(el, 'input[inputmode="numeric"]', '5');
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/public/portal/prayer');
    expect(req.request.body.request).toBe('Pray for my family');
    expect(req.request.body.name).toBeUndefined();
    req.flush(ok({ received: true }));
    f.detectChanges();
    expect(el.textContent).toContain('We have received your request');
  });
});

describe('Register', () => {
  it('refuses a weak password and, once accepted, says an administrator must approve', () => {
    const { f, http, el } = setup(Register);
    http.expectOne('/api/v1/public/challenge').flush(ok({ question: 'What is 6 + 1?', token: 'tr' }));
    type(el, '#rg-first', 'New'); type(el, '#rg-last', 'Member'); type(el, '#rg-email', 'new@example.org'); type(el, '#rg-pw', 'weak');
    el.querySelector<HTMLInputElement>('input[formControlName="consent"]')!.click();
    type(el, 'input[inputmode="numeric"]', '7');
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    f.detectChanges();
    http.expectNone('/api/v1/public/register');
    expect(el.textContent).toContain('at least 10 characters');

    type(el, '#rg-pw', 'Welcome12345');
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/public/register');
    expect(req.request.body).toMatchObject({ firstName: 'New', email: 'new@example.org', password: 'Welcome12345', consent: true });
    req.flush(ok({ received: true }), { status: 202, statusText: 'Accepted' });
    f.detectChanges();
    expect(el.textContent).toContain('once an administrator approves it');
  });
});
