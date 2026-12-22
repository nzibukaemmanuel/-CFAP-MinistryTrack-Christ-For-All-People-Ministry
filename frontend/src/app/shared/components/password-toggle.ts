import { Directive, ElementRef, OnDestroy, OnInit, Renderer2, inject } from '@angular/core';

/**
 * Adds a Show/Hide button to a password field so people can check what they typed.
 * The button is inserted next to the input; the input keeps its form binding and its label.
 */
@Directive({ selector: 'input[appPasswordToggle]' })
export class PasswordToggle implements OnInit, OnDestroy {
  private readonly input = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;
  private readonly renderer = inject(Renderer2);
  private wrapper?: HTMLElement;
  private stop?: () => void;

  ngOnInit(): void {
    const parent = this.input.parentNode;
    if (!parent) return;
    this.wrapper = this.renderer.createElement('div');
    this.renderer.setStyle(this.wrapper, 'position', 'relative');
    this.renderer.insertBefore(parent, this.wrapper, this.input);
    this.renderer.appendChild(this.wrapper, this.input);
    this.renderer.setStyle(this.input, 'padding-right', '4.5rem');

    const button: HTMLButtonElement = this.renderer.createElement('button');
    button.type = 'button';
    button.textContent = 'Show';
    button.setAttribute('aria-pressed', 'false');
    button.setAttribute('aria-label', 'Show');
    button.className = 'absolute inset-y-0 right-0 px-3 text-sm font-medium text-brand underline dark:text-white';
    this.stop = this.renderer.listen(button, 'click', () => {
      const show = this.input.type === 'password';
      this.input.type = show ? 'text' : 'password';
      button.textContent = show ? 'Hide' : 'Show';
      button.setAttribute('aria-label', show ? 'Hide' : 'Show');
      button.setAttribute('aria-pressed', String(show));
    });
    this.renderer.appendChild(this.wrapper, button);
  }

  ngOnDestroy(): void { this.stop?.(); }
}
