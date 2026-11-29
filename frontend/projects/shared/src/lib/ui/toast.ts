import { ChangeDetectionStrategy, Component, Injectable, inject, signal } from '@angular/core';
import { LucideCircleAlert, LucideCircleCheck } from '@lucide/angular';

export interface RlToastMessage {
  readonly id: number;
  readonly text: string;
  readonly tone: 'success' | 'danger';
}

const TOAST_MS = 4000;

/** Short confirmations at the top of the screen ("Guardamos los cambios"). They go away by themselves. */
@Injectable({ providedIn: 'root' })
export class RlToastService {
  private nextId = 0;
  private readonly items = signal<readonly RlToastMessage[]>([]);
  readonly toasts = this.items.asReadonly();

  show(text: string, tone: RlToastMessage['tone'] = 'success'): void {
    const toast = { id: this.nextId++, text, tone };
    this.items.update((items) => [...items.slice(-2), toast]);
    setTimeout(() => this.dismiss(toast.id), TOAST_MS);
  }

  dismiss(id: number): void {
    this.items.update((items) => items.filter((item) => item.id !== id));
  }
}

/** Where toasts show. The shells place one; the region is always there, so screen readers hear each new toast. */
@Component({
  selector: 'rl-toasts',
  imports: [LucideCircleAlert, LucideCircleCheck],
  template: `
    <div class="rl-toasts" aria-live="polite">
      @for (toast of toasts(); track toast.id) {
        <div class="rl-toast" [attr.data-tone]="toast.tone">
          @if (toast.tone === 'danger') {
            <svg lucideCircleAlert [size]="18" aria-hidden="true"></svg>
          } @else {
            <svg lucideCircleCheck [size]="18" aria-hidden="true"></svg>
          }
          <span>{{ toast.text }}</span>
        </div>
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlToasts {
  protected readonly toasts = inject(RlToastService).toasts;
}
