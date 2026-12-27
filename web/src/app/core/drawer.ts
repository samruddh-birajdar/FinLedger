import { Component, ElementRef, effect, input, output, viewChild } from '@angular/core';

/**
 * Side panel built on the native <dialog> element (focus trapping, Escape to close and the backdrop come from
 * the browser). Keeps the original FinLedger drawer look.
 */
@Component({
  selector: 'app-drawer',
  template: `
    <dialog #dialog (cancel)="$event.preventDefault(); close()" [attr.aria-label]="heading()">
      @if (open()) {
        <div class="drawerHead">
          <h2>{{ heading() }}</h2>
          <button type="button" aria-label="Close" [disabled]="busy()" (click)="close()">
            <svg aria-hidden="true"><use href="icons.svg#x" /></svg>
          </button>
        </div>
        <ng-content />
      }
    </dialog>
  `,
})
export class Drawer {
  open = input.required<boolean>();
  heading = input.required<string>();
  busy = input(false);
  closed = output<void>();
  private dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private returnFocus?: HTMLElement;

  constructor() {
    effect(() => {
      const el = this.dialog().nativeElement;
      if (this.open() && !el.open) {
        this.returnFocus = document.activeElement as HTMLElement;
        el.showModal();
        setTimeout(() => el.querySelector<HTMLElement>('input:not([type=file]),textarea,select')?.focus());
      } else if (!this.open() && el.open) {
        el.close();
        this.returnFocus?.focus();
      }
    });
  }

  close() {
    if (!this.busy()) this.closed.emit();
  }
}
