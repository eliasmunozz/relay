import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { RlAlert } from './alert';
import { RlBadge, RlStatus } from './badge';
import { RlButton } from './button';
import { RlField } from './field';
import { RlFold } from './fold';
import { RlPage, RlPageNav } from './page';
import { RlSideNav } from './side-nav';
import { RlToastService, RlToasts } from './toast';

@Component({
  imports: [RlButton, RlBadge, RlStatus, RlAlert, RlField, RlFold, RlPage, RlPageNav, RlSideNav, RlToasts],
  template: `
    <rl-page title="Estructura" backLink="/ajustes" backLabel="Ajustes">
      <rl-side-nav rlPageNav title="Ajustes" [links]="links" />
      <button type="button" rlButton="primary" rlSize="sm" class="save">Guardar</button>
      <a rlButton rlIconOnly aria-label="Editar" class="edit">E</a>
      <rl-status value="ACTIVE" [labels]="statuses" />
      <rl-status value="ODD" [labels]="statuses" />
      <rl-alert tone="danger" class="error">No pudimos guardar.</rl-alert>
      <rl-alert tone="success" class="done">Guardamos.</rl-alert>
      <rl-field label="Correo" for="email" help="El de trabajo." [error]="error()" required>
        <input id="email" />
      </rl-field>
      <rl-fold title="Datos">
        <p class="inside">Adentro</p>
      </rl-fold>
    </rl-page>
    <rl-toasts />
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class Host {
  readonly error = signal<string | null>(null);
  readonly statuses = { ACTIVE: { tone: 'success', label: 'Activo' } } as const;
  readonly links = [
    { label: 'Equipo', link: '/ajustes/equipo' },
    { label: 'Sitios y áreas', link: '/ajustes/estructura', also: ['/ajustes/canales'] },
  ];
}

describe('shared ui', () => {
  let fixture: ComponentFixture<Host>;
  let element: HTMLElement;

  async function setUp(url = '/ajustes/estructura'): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideRouter([{ path: '**', children: [] }])] });
    await TestBed.inject(Router).navigateByUrl(url);
    fixture = TestBed.createComponent(Host);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
  }

  afterEach(() => vi.useRealTimers());

  it('renders a page without a shell: own title, back link, nav column', async () => {
    await setUp();

    expect(element.querySelector('h1')?.textContent).toBe('Estructura');
    expect(element.querySelector('.rl-actionbar a')?.getAttribute('href')).toBe('/ajustes');
    expect(element.querySelector('.rl-content')?.classList).toContain('has-nav');
    expect(element.querySelector('footer')?.textContent).toContain('Relay');
  });

  it('styles native buttons and links', async () => {
    await setUp();

    const save = element.querySelector('.save')?.classList;
    const edit = element.querySelector('.edit')?.classList;
    expect([save?.contains('rl-btn'), save?.contains('rl-btn-primary'), save?.contains('rl-btn-sm')]).toEqual([true, true, true]);
    expect([edit?.contains('rl-btn-secondary'), edit?.contains('rl-btn-icon')]).toEqual([true, true]);
  });

  it('labels statuses from the map, and unknown ones as they are', async () => {
    await setUp();

    const badges = Array.from(element.querySelectorAll('rl-badge'));
    expect(badges.map((badge) => [badge.getAttribute('data-tone'), badge.textContent])).toEqual([
      ['success', 'Activo'],
      ['neutral', 'ODD'],
    ]);
  });

  it('announces errors at once and the rest politely', async () => {
    await setUp();

    expect(element.querySelector('rl-alert.error')?.getAttribute('role')).toBe('alert');
    expect(element.querySelector('rl-alert.done')?.getAttribute('role')).toBe('status');
  });

  it('ties the field label, help and error to the control id', async () => {
    await setUp();

    expect(element.querySelector('label')?.getAttribute('for')).toBe('email');
    expect(element.querySelector('#email-help')?.textContent).toBe('El de trabajo.');
    expect(element.querySelector('#email-error')).toBeNull();

    fixture.componentInstance.error.set('Escribe un correo.');
    fixture.detectChanges();
    expect(element.querySelector('#email-error')?.textContent).toContain('Escribe un correo.');
  });

  it('folds a block and keeps it in the DOM', async () => {
    await setUp();
    const head = element.querySelector<HTMLButtonElement>('.rl-fold-head') as HTMLButtonElement;
    const body = element.querySelector<HTMLElement>('.rl-fold-body') as HTMLElement;

    expect(head.getAttribute('aria-expanded')).toBe('true');
    expect(head.getAttribute('aria-controls')).toBe(body.id);
    head.click();
    fixture.detectChanges();
    expect(head.getAttribute('aria-expanded')).toBe('false');
    expect(body.hidden).toBe(true);
    expect(body.querySelector('.inside')).not.toBeNull();
  });

  it('marks the current side link, also for the paths that belong to it', async () => {
    await setUp('/ajustes/canales/ch-1');

    const current = element.querySelectorAll('rl-side-nav a[aria-current="page"]');
    expect(Array.from(current, (link) => link.textContent?.trim())).toEqual(['Sitios y áreas']);
  });

  it('shows toasts and lets them go', async () => {
    vi.useFakeTimers();
    await setUp();
    const toasts = TestBed.inject(RlToastService);

    toasts.show('Guardamos los cambios.');
    fixture.detectChanges();
    expect(element.querySelector('.rl-toasts')?.textContent).toContain('Guardamos los cambios.');

    vi.advanceTimersByTime(4000);
    fixture.detectChanges();
    expect(element.querySelector('.rl-toast')).toBeNull();
  });
});
