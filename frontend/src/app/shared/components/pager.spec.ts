import { TestBed } from '@angular/core/testing';
import { PAGE_SIZE, Pager, slicePage } from './pager';

describe('Pager', () => {
  it('uses 10 rows per page and slices in-memory lists accordingly', () => {
    expect(PAGE_SIZE).toBe(10);
    const rows = Array.from({ length: 23 }, (_, i) => i);
    expect(slicePage(rows, 0)).toHaveLength(10);
    expect(slicePage(rows, 2)).toEqual([20, 21, 22]);
  });

  it('shows the range, disables Previous on the first page and emits page changes', () => {
    const f = TestBed.createComponent(Pager);
    f.componentRef.setInput('page', 0);
    f.componentRef.setInput('total', 23);
    f.componentRef.setInput('noun', 'user');
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Showing 1-10 of 23 users');
    expect(el.textContent).toContain('Page 1 of 3');
    const [prev, next] = Array.from(el.querySelectorAll('button'));
    expect(prev.disabled).toBe(true);
    const seen: number[] = [];
    f.componentInstance.pageChange.subscribe(p => seen.push(p));
    next.click();
    expect(seen).toEqual([1]);
  });
});
