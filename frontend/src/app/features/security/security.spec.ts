import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '../../core/auth/auth.service';
import { ToastService } from '../../core/services/toast.service';
import { SecurityPage } from './security-page';

const ok = (data: unknown) => ({ success: true, data, timestamp: '' });

describe('SecurityPage', () => {
  const refresh = vi.fn();
  const setup = (required = false) => {
    refresh.mockReset(); refresh.mockReturnValue({ subscribe: () => undefined });
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(),
      { provide: ToastService, useValue: { success: () => undefined, error: () => undefined } },
      { provide: AuthService, useValue: { mfaSetupRequired: signal(required), user: signal({ email: 'a@b.org' }), refresh } }] });
    const f = TestBed.createComponent(SecurityPage);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    return { f, http, el: f.nativeElement as HTMLElement };
  };

  it('walks through setup: QR and key, a code, then the recovery codes shown once', () => {
    const { f, http, el } = setup(true);
    http.expectOne('/api/v1/auth/mfa').flush(ok({ enabled: false, requiredByPolicy: true, recoveryCodesLeft: 0 }));
    f.detectChanges();
    expect(el.textContent).toContain('Your church requires two-step sign-in');
    expect(el.textContent).toContain('protected by your password only');
    (Array.from(el.querySelectorAll('button')).find(b => b.textContent?.includes('Set up two-step sign-in')) as HTMLButtonElement).click();
    http.expectOne('/api/v1/auth/mfa/setup').flush(ok({ secret: 'ABCDEFGH', otpauthUri: 'otpauth://totp/x', qrImage: 'data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=' }));
    f.detectChanges();
    expect(el.querySelector('[data-testid=mfa-secret]')?.textContent).toContain('ABCDEFGH');
    expect((el.querySelector('img') as HTMLImageElement).src).toContain('data:image/svg+xml;base64,');
    const input = el.querySelector('#mfa-code') as HTMLInputElement;
    input.value = '123456'; input.dispatchEvent(new Event('input'));
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/auth/mfa/confirm');
    expect(req.request.body).toEqual({ code: '123456' });
    req.flush(ok({ codes: ['AAAAA-BBBBB', 'CCCCC-DDDDD'] }));
    http.expectOne('/api/v1/auth/mfa').flush(ok({ enabled: true, requiredByPolicy: true, recoveryCodesLeft: 2 }));
    f.detectChanges();
    expect(el.querySelector('[data-testid=recovery-codes]')?.textContent).toContain('AAAAA-BBBBB');
    (Array.from(el.querySelectorAll('button')).find(b => b.textContent?.includes('I have saved them')) as HTMLButtonElement).click();
    f.detectChanges();
    // the codes are gone, and a restricted session is refreshed so the rest of the app opens
    expect(el.querySelector('[data-testid=recovery-codes]')).toBeNull();
    expect(refresh).toHaveBeenCalled();
    expect(el.textContent).toContain('2 recovery codes left');
    // required for everyone, so there is no way to turn it off
    expect(el.textContent).not.toContain('Turn off');
  });

  it('turns off only with a password and a code, and says why when the church requires it', () => {
    const { f, http, el } = setup();
    http.expectOne('/api/v1/auth/mfa').flush(ok({ enabled: true, requiredByPolicy: false, recoveryCodesLeft: 9 }));
    f.detectChanges();
    (Array.from(el.querySelectorAll('button')).find(b => b.textContent?.trim() === 'Turn off') as HTMLButtonElement).click();
    f.detectChanges();
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/auth/mfa/disable');
    const pw = el.querySelector('#mfa-pw') as HTMLInputElement; pw.value = 'secret'; pw.dispatchEvent(new Event('input'));
    const code = el.querySelector('#mfa-off-code') as HTMLInputElement; code.value = 'AAAAA-BBBBB'; code.dispatchEvent(new Event('input'));
    (el.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/auth/mfa/disable');
    expect(req.request.body).toEqual({ password: 'secret', code: 'AAAAA-BBBBB' });
    req.flush(ok({ enabled: false, requiredByPolicy: false, recoveryCodesLeft: 0 }));
    f.detectChanges();
    expect(el.textContent).toContain('protected by your password only');
  });
});
