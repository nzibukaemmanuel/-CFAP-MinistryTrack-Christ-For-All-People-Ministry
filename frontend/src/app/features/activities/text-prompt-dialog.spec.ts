import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { TextPromptDialog, TextPromptData } from './activity-dialogs';

function open(data: TextPromptData) {
  const close = vi.fn();
  TestBed.configureTestingModule({ providers: [{ provide: MAT_DIALOG_DATA, useValue: data }, { provide: MatDialogRef, useValue: { close } }] });
  const f = TestBed.createComponent(TextPromptDialog);
  f.detectChanges();
  return { el: f.nativeElement as HTMLElement, f, close };
}

describe('TextPromptDialog', () => {
  const base: TextPromptData = { title: 'Cancel', label: 'Reason', required: true, confirmLabel: 'Confirm' };

  it('refuses a blank required reason', () => {
    const { el, f, close } = open(base);
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(close).not.toHaveBeenCalled();
    expect(el.textContent).toContain('This is required.');
  });

  it('returns the trimmed text when valid', () => {
    const { el, f, close } = open(base);
    const ta = el.querySelector('textarea')!;
    ta.value = '  Rain  ';
    ta.dispatchEvent(new Event('input'));
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(close).toHaveBeenCalledWith({ text: 'Rain', option: undefined, percent: undefined });
  });

  it('allows an empty optional comment', () => {
    const { el, close } = open({ ...base, required: false });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    expect(close).toHaveBeenCalledWith({ text: '', option: undefined, percent: undefined });
  });
});
