import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { Login } from './login';

describe('Login', () => {
  const login = vi.fn();
  beforeEach(() => {
    login.mockReset();
    TestBed.configureTestingModule({
      imports: [Login],
      providers: [provideRouter([]), { provide: AuthService, useValue: { login, isAuthenticated: signal(false) } }],
    });
  });

  const render = () => {
    const f = TestBed.createComponent(Login);
    f.detectChanges();
    return f;
  };
  const type = (f: ReturnType<typeof render>, id: string, value: string) => {
    const el = f.nativeElement.querySelector(`#${id}`) as HTMLInputElement;
    el.value = value;
    el.dispatchEvent(new Event('input'));
  };

  it('does not submit an empty or invalid form and shows validation messages', async () => {
    const f = render();
    (f.nativeElement.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    await f.whenStable();
    f.detectChanges();
    expect(login).not.toHaveBeenCalled();
    expect(f.nativeElement.textContent).toContain('Enter a valid email address.');
    expect(f.nativeElement.textContent).toContain('Password is required.');
  });

  it('shows the server error when credentials are rejected', async () => {
    login.mockReturnValue(throwError(() => ({ status: 401, code: 'INVALID_CREDENTIALS', message: 'Invalid email or password', fieldErrors: [] })));
    const f = render();
    type(f, 'email', 'a@b.org'); type(f, 'password', 'whatever');
    (f.nativeElement.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(f.nativeElement.querySelector('[role=alert]').textContent).toContain('Invalid email or password');
  });

  it('navigates to the change-password page when a temporary password is in use', async () => {
    login.mockReturnValue(of({ user: { mustChangePassword: true } }));
    const f = render();
    const nav = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    type(f, 'email', 'a@b.org'); type(f, 'password', 'whatever');
    (f.nativeElement.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    expect(nav).toHaveBeenCalledWith('/change-password');
  });
});
