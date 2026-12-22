import { TestBed } from '@angular/core/testing';
import { RowActions } from './row-actions';

describe('RowActions', () => {
  function render(items: { label: string; run: () => void; hidden?: boolean; danger?: boolean }[]) {
    const f = TestBed.createComponent(RowActions);
    f.componentRef.setInput('items', items);
    f.componentRef.setInput('label', 'Actions for Joy');
    f.detectChanges();
    return f;
  }

  it('renders no menu button when every action is hidden', () => {
    const f = render([{ label: 'Edit', run: () => undefined, hidden: true }]);
    expect(f.nativeElement.querySelector('button')).toBeNull();
  });

  it('opens a menu with only the permitted actions and runs the chosen one', async () => {
    const run = vi.fn();
    const f = render([{ label: 'Edit', run }, { label: 'Remove', run: () => undefined, hidden: true }, { label: 'Deactivate', danger: true, run: () => undefined }]);
    const trigger: HTMLButtonElement = f.nativeElement.querySelector('button');
    expect(trigger.getAttribute('aria-label')).toBe('Actions for Joy');
    trigger.click();
    f.detectChanges();
    await f.whenStable();
    const items = Array.from(document.querySelectorAll<HTMLElement>('[role=menuitem]'));
    expect(items.map(i => i.textContent!.trim())).toEqual(['Edit', 'Deactivate']);
    items[0].click();
    expect(run).toHaveBeenCalledOnce();
  });
});
