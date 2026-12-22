import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ToastService } from '../../core/services/toast.service';
import { SettingsPage } from './settings-page';

describe('SettingsPage', () => {
  it('loads current values, blocks an invalid colour and saves valid ones', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), { provide: ToastService, useValue: { success: () => undefined, error: () => undefined } }] });
    const f = TestBed.createComponent(SettingsPage);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const cur = { appName: 'A', churchName: 'C', churchAbbreviation: 'CF', primaryColor: '#112233', accentColor: '#445566', currency: 'rwf', defaultRequiresApproval: true, emailNotifications: false, mfaRequired: false };
    http.expectOne('/api/v1/settings').flush({ success: true, data: cur, timestamp: '' });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const pri = el.querySelector('#s-pri') as HTMLInputElement;
    expect(pri.value).toBe('#112233');
    pri.value = 'blue'; pri.dispatchEvent(new Event('input'));
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/settings');
    pri.value = '#AABBCC'; pri.dispatchEvent(new Event('input'));
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne(r => r.method === 'PUT' && r.url === '/api/v1/settings');
    expect(req.request.body.primaryColor).toBe('#AABBCC');
    expect(req.request.body.currency).toBe('RWF');
    expect(req.request.body.defaultRequiresApproval).toBe(true);
    expect(req.request.body.emailNotifications).toBe(false);
    expect(req.request.body.mfaRequired).toBe(false);
  });
});
