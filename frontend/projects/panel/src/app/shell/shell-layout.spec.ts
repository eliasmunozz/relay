import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RlPage } from '@relay/shared';
import { afterEach, describe, expect, it } from 'vitest';
import { sessionExpiredInterceptor } from '../api/session-expired.interceptor';
import { SessionState } from '../api/session-state';
import { panelSession } from '../testing/session-fixtures';
import { ShellLayout } from './shell-layout';

@Component({
  imports: [RlPage],
  template: '<rl-page title="Bandeja" />',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class StubPage {}

describe('ShellLayout', () => {
  let fixture: ComponentFixture<ShellLayout>;
  let element: HTMLElement;

  async function setUp(organizations: number, role: 'OWNER' | 'ADMIN' | 'AGENT' = 'OWNER') {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', component: StubPage }]),
        provideHttpClient(withInterceptors([sessionExpiredInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    TestBed.inject(SessionState).setSession(panelSession('READY', { organizations, role }));
    fixture = TestBed.createComponent(ShellLayout);
    element = fixture.nativeElement as HTMLElement;
    await TestBed.inject(Router).navigateByUrl('/bandeja');
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  afterEach(() => fixture.destroy());

  function navLabels(): string[] {
    return Array.from(
      element.querySelectorAll('nav[aria-label="Principal"] .rl-nav-link'),
      (link) => link.textContent?.trim() ?? '',
    ).filter((label) => label !== 'Componentes'); // development only
  }

  function accountButton(): HTMLButtonElement {
    return element.querySelector('button.rl-user-btn') as HTMLButtonElement;
  }

  it('renders the main sections, with settings in a submenu', async () => {
    await setUp(1);

    expect(navLabels()).toEqual(['Bandeja', 'Contactos', 'Reportes', 'Bot', 'Ajustes']);
    expect(element.querySelector('a[aria-current="page"]')?.textContent).toContain('Bandeja');
  });

  it('does not offer settings to an agent', async () => {
    await setUp(1, 'AGENT');

    expect(navLabels()).not.toContain('Ajustes');
  });

  it('opens the settings submenu with its pages', async () => {
    await setUp(1);
    const trigger = Array.from(element.querySelectorAll('button.rl-nav-link')).find((button) =>
      button.textContent?.includes('Ajustes'),
    ) as HTMLButtonElement;

    trigger.click();
    fixture.detectChanges();

    const links = Array.from(element.querySelectorAll('nav.rl-flyout a'), (link) => [
      link.textContent?.trim(),
      link.getAttribute('href'),
    ]);
    expect(links).toEqual([
      ['Equipo', '/ajustes/equipo'],
      ['Sitios y áreas', '/ajustes/estructura'],
      ['Horarios y feriados', '/ajustes/horarios'],
      ['Asistente IA', '/ajustes/asistente'],
      ['Categorías de análisis', '/ajustes/categorias'],
    ]);
  });

  it('shows the organization in the top bar, as a link only with several', async () => {
    await setUp(1);
    const topbar = element.querySelector('.rl-topbar') as HTMLElement;

    expect(topbar.querySelector('h1')?.textContent).toBe('Bandeja');
    expect(topbar.querySelector('.rl-org-switch')?.textContent).toContain('Empresa Norte');
    expect(topbar.querySelector('a.rl-org-switch')).toBeNull();
  });

  it('links the organization to the choice with several organizations', async () => {
    await setUp(2);

    expect(element.querySelector('a.rl-org-switch')?.getAttribute('href')).toBe('/organizacion');
    expect(element.querySelector('.rl-drawer-foot a')?.getAttribute('href')).toBe('/organizacion');
  });

  it('opens the account menu with the user', async () => {
    await setUp(1);

    accountButton().click();
    fixture.detectChanges();

    const menu = document.querySelector('.cdk-overlay-container [role="menu"]');
    expect(accountButton().getAttribute('aria-expanded')).toBe('true');
    expect(menu?.textContent).toContain('Ana Pérez');
    expect(menu?.textContent).toContain('Propietario');
    expect(
      Array.from(menu?.querySelectorAll('[role="menuitem"]') ?? [], (item) =>
        item.textContent?.trim(),
      ),
    ).toEqual(['Cambiar contraseña', 'Salir']);
  });
});
