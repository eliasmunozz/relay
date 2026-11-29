import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { RlConfirmDialog, RlDialog } from './dialog';

@Component({
  imports: [RlDialog, RlConfirmDialog],
  template: `
    @if (open()) {
      <rl-dialog title="Invitar" [busy]="busy()" (closed)="onClosed()">
        <input id="email" />
        <button rlDialogFoot type="button" class="save">Guardar</button>
      </rl-dialog>
    }
    @if (confirming()) {
      <rl-confirm-dialog
        title="¿Eliminar?"
        message="No se puede deshacer."
        confirmLabel="Eliminar"
        danger
        (confirmed)="confirmed = confirmed + 1"
        (cancelled)="confirming.set(false)"
      />
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class Host {
  readonly open = signal(true);
  readonly busy = signal(false);
  readonly confirming = signal(false);
  closedCount = 0;
  confirmed = 0;

  onClosed(): void {
    this.closedCount++;
    this.open.set(false);
  }
}

function overlay(): HTMLElement {
  const container = document.querySelector<HTMLElement>('.cdk-overlay-container');
  if (!container) {
    throw new Error('Missing overlay container');
  }
  return container;
}

function pressEscape(): void {
  const pane = overlay().querySelector('.cdk-dialog-container') as HTMLElement;
  pane.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
}

describe('RlDialog', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    await fixture.whenStable();
  });

  afterEach(() => fixture.destroy());

  it('opens in the overlay, named by its title', () => {
    const container = overlay().querySelector('[role="dialog"]');
    const titleId = container?.getAttribute('aria-labelledby') ?? '';

    expect(overlay().querySelector(`#${titleId}`)?.textContent).toContain('Invitar');
    expect(overlay().querySelector('.rl-dialog-body #email')).not.toBeNull();
    expect(overlay().querySelector('.rl-dialog-foot .save')).not.toBeNull();
  });

  it('closes with the close button and tells the parent', async () => {
    overlay().querySelector<HTMLButtonElement>('button[aria-label="Cerrar"]')?.click();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(fixture.componentInstance.closedCount).toBe(1);
    expect(overlay().querySelector('.rl-dialog')).toBeNull();
  });

  it('closes with Escape', async () => {
    pressEscape();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(fixture.componentInstance.closedCount).toBe(1);
  });

  it('stays open while busy', async () => {
    fixture.componentInstance.busy.set(true);
    fixture.detectChanges();
    pressEscape();
    fixture.detectChanges();
    await fixture.whenStable();

    expect(fixture.componentInstance.closedCount).toBe(0);
    expect(
      overlay().querySelector<HTMLButtonElement>('button[aria-label="Cerrar"]')?.disabled,
    ).toBe(true);
  });

  it('closes quietly when the parent removes it', async () => {
    fixture.componentInstance.open.set(false);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(overlay().querySelector('.rl-dialog')).toBeNull();
    expect(fixture.componentInstance.closedCount).toBe(0);
  });

  it('confirms and cancels', async () => {
    fixture.componentInstance.open.set(false);
    fixture.componentInstance.confirming.set(true);
    fixture.detectChanges();
    await fixture.whenStable();

    overlay().querySelector<HTMLButtonElement>('button[data-confirm]')?.click();
    expect(fixture.componentInstance.confirmed).toBe(1);

    const cancel = Array.from(overlay().querySelectorAll('button')).find(
      (button) => button.textContent?.trim() === 'Cancelar',
    );
    cancel?.click();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(overlay().querySelector('.rl-dialog')).toBeNull();
  });
});
