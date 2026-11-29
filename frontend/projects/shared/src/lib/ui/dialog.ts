import { Dialog, DialogRef } from '@angular/cdk/dialog';
import {
  AfterViewInit,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  TemplateRef,
  ViewContainerRef,
  booleanAttribute,
  effect,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';
import { LucideX } from '@lucide/angular';
import { Subscription } from 'rxjs';
import { RlButton } from './button';

let nextId = 0;

/** First control in the body, else the first footer button (Cancel in a confirmation). */
const AUTO_FOCUS =
  '.rl-dialog-body [autofocus], .rl-dialog-body input:not([type=hidden]):not([readonly]), .rl-dialog-body select, .rl-dialog-body textarea, .rl-dialog-foot button';

/**
 * Modal dialog on the CDK overlay. It opens when created and emits `closed` when it closes (Escape, the backdrop or
 * the close button); the parent removes it from the view on `closed`. Footer buttons go in `[rlDialogFoot]`.
 * While busy it cannot be closed, so a pending request is not orphaned.
 */
@Component({
  selector: 'rl-dialog',
  imports: [LucideX],
  template: `
    <ng-template #panel>
      <div class="rl-dialog">
        <div class="rl-dialog-head">
          <h2 [id]="titleId">{{ title() }}</h2>
          <button
            type="button"
            class="rl-icon-btn"
            aria-label="Cerrar"
            [disabled]="busy()"
            (click)="close()"
          >
            <svg lucideX [size]="20" aria-hidden="true"></svg>
          </button>
        </div>
        <div class="rl-dialog-body"><ng-content /></div>
        <div class="rl-dialog-foot"><ng-content select="[rlDialogFoot]" /></div>
      </div>
    </ng-template>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: none' },
})
export class RlDialog implements AfterViewInit {
  readonly title = input.required<string>();
  readonly busy = input(false, { transform: booleanAttribute });
  readonly wide = input(false, { transform: booleanAttribute });
  readonly closed = output<void>();

  protected readonly titleId = `rl-dialog-title-${nextId++}`;
  private readonly dialog = inject(Dialog);
  private readonly viewContainerRef = inject(ViewContainerRef);
  private readonly panel = viewChild.required<TemplateRef<unknown>>('panel');
  private ref: DialogRef<unknown, unknown> | null = null;
  private subscription: Subscription | null = null;

  constructor() {
    effect(() => {
      const busy = this.busy();
      if (this.ref) {
        this.ref.disableClose = busy;
      }
    });
    inject(DestroyRef).onDestroy(() => {
      // Removed by the parent: close quietly, without emitting from a destroyed component
      this.subscription?.unsubscribe();
      this.ref?.close();
      this.ref = null;
    });
  }

  ngAfterViewInit(): void {
    this.ref = this.dialog.open(this.panel(), {
      viewContainerRef: this.viewContainerRef,
      ariaLabelledBy: this.titleId,
      panelClass: this.wide() ? ['rl-dialog-pane', 'is-wide'] : 'rl-dialog-pane',
      backdropClass: 'rl-dialog-backdrop',
      disableClose: this.busy(),
      autoFocus: AUTO_FOCUS,
      restoreFocus: true,
    });
    this.subscription = this.ref.closed.subscribe(() => {
      this.ref = null;
      this.closed.emit();
    });
  }

  close(): void {
    if (!this.busy()) {
      this.ref?.close();
    }
  }
}

/**
 * Asks for a confirmation before an action. The parent runs the action on `confirmed` and closes the dialog by
 * removing it from the view; while busy, both buttons wait.
 */
@Component({
  selector: 'rl-confirm-dialog',
  imports: [RlDialog, RlButton],
  template: `
    <rl-dialog [title]="title()" [busy]="busy()" (closed)="cancelled.emit()">
      <p class="rl-muted">{{ message() }}</p>
      <ng-container rlDialogFoot>
        <button type="button" rlButton="ghost" [disabled]="busy()" (click)="cancelled.emit()">
          Cancelar
        </button>
        <button
          type="button"
          [rlButton]="danger() ? 'danger' : 'primary'"
          data-confirm
          [disabled]="busy()"
          (click)="confirmed.emit()"
        >
          {{ busy() ? 'Espera…' : confirmLabel() }}
        </button>
      </ng-container>
    </rl-dialog>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: none' },
})
export class RlConfirmDialog {
  readonly title = input.required<string>();
  readonly message = input.required<string>();
  readonly confirmLabel = input.required<string>();
  readonly danger = input(false, { transform: booleanAttribute });
  readonly busy = input(false, { transform: booleanAttribute });
  readonly confirmed = output<void>();
  readonly cancelled = output<void>();
}
