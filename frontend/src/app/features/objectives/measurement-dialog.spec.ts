import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Indicator } from './objectives.api';
import { MeasurementDialog } from './objective-dialogs';

const indicator = (type: Indicator['type']): Indicator => ({ id: 'i1', name: 'Members', type, unit: null, target: 10, baseline: 0, lowerIsBetter: false, active: true, measurements: [] });

function open(type: Indicator['type']) {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(),
    { provide: MAT_DIALOG_DATA, useValue: { objectiveId: 'o1', indicator: indicator(type) } }, { provide: MatDialogRef, useValue: { close: vi.fn() } }] });
  const f = TestBed.createComponent(MeasurementDialog);
  f.detectChanges();
  return { f, el: f.nativeElement as HTMLElement };
}

describe('MeasurementDialog', () => {
  it('asks for a value on a numeric indicator and rejects an empty one', () => {
    const { f, el } = open('COUNT');
    expect(el.querySelector('#m-val')).not.toBeNull();
    expect(el.querySelector('#m-rating')).toBeNull();
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(el.textContent).toContain('Enter a value of 0 or more.');
  });

  it('asks for a rating on a qualitative indicator', () => {
    const { f, el } = open('QUALITATIVE');
    expect(el.querySelector('#m-rating')).not.toBeNull();
    expect(el.querySelector('#m-val')).toBeNull();
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(el.textContent).toContain('Choose a rating.');
  });
});
