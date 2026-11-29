import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, RouterLink, RouterOutlet, provideRouter } from '@angular/router';
import { LucideSettings } from '@lucide/angular';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { RlNavFlyout } from './nav-flyout';
import { RlPage } from './page';
import { RlShell, RlShellTools } from './shell';

@Component({
  imports: [RlPage],
  template: `<rl-page title="Equipo"><span rlPageMeta>3 personas</span><p>Contenido</p></rl-page>`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class TeamPage {}

@Component({
  imports: [RlShell, RlShellTools, RlNavFlyout, RouterLink, RouterOutlet],
  template: `
    <rl-shell homeLink="/bandeja">
      <a rlShellNav class="rl-nav-link" routerLink="/bandeja">Bandeja</a>
      <rl-nav-flyout rlShellNav label="Ajustes" [icon]="settingsIcon" activePath="/ajustes">
        <a class="rl-flyout-link" routerLink="/ajustes/equipo">Equipo</a>
      </rl-nav-flyout>
      <ng-template rlShellTools><button type="button" class="tool">Cuenta</button></ng-template>
      <router-outlet />
    </rl-shell>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class Host {
  readonly settingsIcon = LucideSettings;
}

describe('RlShell', () => {
  let fixture: ComponentFixture<Host>;
  let element: HTMLElement;

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'bandeja', component: TeamPage },
          { path: 'ajustes/equipo', component: TeamPage },
        ]),
      ],
    });
    fixture = TestBed.createComponent(Host);
    element = fixture.nativeElement as HTMLElement;
    await TestBed.inject(Router).navigateByUrl('/bandeja');
    await settle();
  });

  afterEach(() => fixture.destroy());

  function sidebar(): HTMLElement {
    return element.querySelector('.rl-sidebar') as HTMLElement;
  }

  function menuToggle(): HTMLButtonElement {
    return element.querySelector('button[aria-label="Abrir el menú"]') as HTMLButtonElement;
  }

  it('puts the page title in the top bar with the shell tools', () => {
    const topbar = element.querySelector('.rl-topbar');

    expect(topbar?.querySelector('h1')?.textContent).toBe('Equipo');
    expect(topbar?.querySelector('button.tool')).not.toBeNull();
    expect(menuToggle()).not.toBeNull();
    expect(element.querySelector('.rl-actionbar')?.textContent).toContain('3 personas');
  });

  it('opens the drawer and closes it with Escape, back on its button', async () => {
    menuToggle().focus();
    menuToggle().click();
    await settle();
    expect(sidebar().classList).toContain('is-open');
    expect(menuToggle().getAttribute('aria-expanded')).toBe('true');

    sidebar().dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    await settle();
    expect(sidebar().classList).not.toContain('is-open');
    expect(document.activeElement).toBe(menuToggle());
  });

  it('closes the drawer after navigating', async () => {
    menuToggle().click();
    await settle();

    await TestBed.inject(Router).navigateByUrl('/ajustes/equipo');
    await settle();
    expect(sidebar().classList).not.toContain('is-open');
  });

  it('opens the flyout and closes it with Escape, back on its trigger', async () => {
    const trigger = Array.from(element.querySelectorAll<HTMLButtonElement>('button.rl-nav-link')).find(
      (button) => button.textContent?.includes('Ajustes'),
    ) as HTMLButtonElement;

    trigger.click();
    await settle();
    expect(trigger.getAttribute('aria-expanded')).toBe('true');
    const panel = element.querySelector('nav.rl-flyout') as HTMLElement;
    expect(panel.getAttribute('aria-label')).toBe('Ajustes');
    expect(panel.querySelector('a')?.textContent).toBe('Equipo');

    panel.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    await settle();
    expect(element.querySelector('nav.rl-flyout')).toBeNull();
    expect(document.activeElement).toBe(trigger);
  });

  it('marks the flyout as current under its path and closes it on navigation', async () => {
    const trigger = Array.from(element.querySelectorAll<HTMLButtonElement>('button.rl-nav-link')).find(
      (button) => button.textContent?.includes('Ajustes'),
    ) as HTMLButtonElement;
    trigger.click();
    await settle();

    (element.querySelector('nav.rl-flyout a') as HTMLAnchorElement).click();
    await settle();
    expect(element.querySelector('nav.rl-flyout')).toBeNull();
    expect(trigger.classList).toContain('is-current');
  });
});
