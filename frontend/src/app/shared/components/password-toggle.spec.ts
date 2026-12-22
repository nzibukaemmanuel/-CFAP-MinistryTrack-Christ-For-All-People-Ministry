import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { PasswordToggle } from './password-toggle';

@Component({ imports: [PasswordToggle], template: '<div><label for="p">Password</label><input id="p" type="password" appPasswordToggle /></div>' })
class Host {}

describe('PasswordToggle', () => {
  it('shows and hides the typed password', () => {
    const f = TestBed.createComponent(Host);
    f.detectChanges();
    const input: HTMLInputElement = f.nativeElement.querySelector('input');
    const button: HTMLButtonElement = f.nativeElement.querySelector('button');
    expect(input.type).toBe('password');
    expect(button.textContent).toBe('Show');
    button.click();
    expect(input.type).toBe('text');
    expect(button.textContent).toBe('Hide');
    button.click();
    expect(input.type).toBe('password');
  });
});
