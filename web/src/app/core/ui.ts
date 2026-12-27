import { Component, input, output } from '@angular/core';
import { LabelPipe } from './format';

/** Coloured status badge. The CSS class is the status itself (PROCESSING, SETTLED, OPEN, ...). */
@Component({
  selector: 'app-pill',
  imports: [LabelPipe],
  template: `<span class="pill" [class]="value()">{{ value() | label }}</span>`,
})
export class Pill {
  value = input.required<string>();
}

/** "1–20 of 57" with previous/next buttons, matching the original table footer. */
@Component({
  selector: 'app-pager',
  template: `
    <footer>
      <span>{{ total() ? page() * size() + 1 : 0 }}–{{ end() }} of {{ total() }} {{ noun() }}</span>
      <div>
        <button aria-label="Previous page" [disabled]="page() === 0" (click)="changed.emit(page() - 1)">
          <svg aria-hidden="true"><use href="icons.svg#chevron-left" /></svg></button
        >{{ page() + 1 }}<button aria-label="Next page" [disabled]="end() >= total()" (click)="changed.emit(page() + 1)">
          <svg aria-hidden="true"><use href="icons.svg#chevron-right" /></svg>
        </button>
      </div>
    </footer>
  `,
})
export class Pager {
  page = input.required<number>();
  size = input.required<number>();
  total = input.required<number>();
  noun = input('records');
  changed = output<number>();
  end() {
    return Math.min((this.page() + 1) * this.size(), this.total());
  }
}
