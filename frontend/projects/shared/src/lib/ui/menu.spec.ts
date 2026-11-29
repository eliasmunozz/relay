import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { RL_MENU } from './menu';

@Component({
  imports: [RL_MENU],
  template: `
    <button type="button" class="trigger" [rlMenuTrigger]="menu" rlMenuAlign="end">Cuenta</button>
    <ng-template #menu>
      <div rlMenu>
        <button type="button" rlMenuItem (rlMenuItemTriggered)="picked = 'password'">Cambiar contraseña</button>
        <button type="button" rlMenuItem rlMenuItemDanger (rlMenuItemTriggered)="picked = 'out'">Salir</button>
      </div>
    </ng-template>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class Host {
  picked = '';
}

describe('RL_MENU', () => {
  let fixture: ComponentFixture<Host>;

  function trigger(): HTMLButtonElement {
    return fixture.nativeElement.querySelector('button.trigger');
  }

  function menu(): HTMLElement | null {
    return document.querySelector('.cdk-overlay-container [role="menu"]');
  }

  beforeEach(() => {
    fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
  });

  afterEach(() => fixture.destroy());

  it('opens on click with its items', () => {
    trigger().click();
    fixture.detectChanges();

    expect(trigger().getAttribute('aria-expanded')).toBe('true');
    expect(menu()?.classList).toContain('rl-menu');
    const items = Array.from(menu()?.querySelectorAll('[role="menuitem"]') ?? []);
    expect(items.map((item) => item.textContent?.trim())).toEqual(['Cambiar contraseña', 'Salir']);
    expect(items[1].classList).toContain('is-danger');
  });

  it('runs the item and closes', () => {
    trigger().click();
    fixture.detectChanges();
    menu()?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')[1].click();
    fixture.detectChanges();

    expect(fixture.componentInstance.picked).toBe('out');
    expect(menu()).toBeNull();
  });

  it('closes with Escape', () => {
    trigger().click();
    fixture.detectChanges();
    menu()?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    fixture.detectChanges();

    expect(menu()).toBeNull();
  });
});
