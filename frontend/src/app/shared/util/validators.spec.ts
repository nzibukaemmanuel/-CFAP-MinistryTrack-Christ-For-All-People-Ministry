import { FormControl, FormGroup } from '@angular/forms';
import { matchesControl, passwordPolicy } from './validators';

describe('validators', () => {
  it('passwordPolicy flags weak passwords and accepts strong ones', () => {
    for (const weak of ['short1A', 'alllowercase123', 'ALLUPPERCASE123', 'NoDigitsHereAtAll']) {
      expect(passwordPolicy(new FormControl(weak))).toEqual({ passwordPolicy: true });
    }
    expect(passwordPolicy(new FormControl('Str0ngPassw0rd'))).toBeNull();
    expect(passwordPolicy(new FormControl(''))).toBeNull(); // emptiness is handled by `required`
  });

  it('matchesControl reports a mismatch with the sibling control', () => {
    const g = new FormGroup({ a: new FormControl('x'), b: new FormControl('y', matchesControl('a')) });
    g.controls.b.updateValueAndValidity();
    expect(g.controls.b.errors).toEqual({ mismatch: true });
    g.controls.b.setValue('x');
    g.controls.a.setValue('z');
    g.controls.b.updateValueAndValidity();
    expect(g.controls.b.errors).toEqual({ mismatch: true });
    g.controls.b.setValue('z');
    expect(g.controls.b.errors).toBeNull();
  });
});
