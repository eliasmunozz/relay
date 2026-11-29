import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RlPage } from '@relay/shared';
import { afterEach, describe, expect, it } from 'vitest';
import { AuthState } from '../api/auth-state';
import { PlatformShell } from './platform-shell';

@Component({
  imports: [RlPage],
  template: '<rl-page title="Clientes" />',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
class StubPage {}

describe('PlatformShell', () => {
  let fixture: ComponentFixture<PlatformShell>;
  let element: HTMLElement;
  let router: Router;

  async function setUp(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', component: StubPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    TestBed.inject(AuthState).setSession('admin@relay.test');
    router = TestBed.inject(Router);
    fixture = TestBed.createComponent(PlatformShell);
    element = fixture.nativeElement as HTMLElement;
    await router.navigateByUrl('/organizaciones');
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  afterEach(() => fixture.destroy());

  it('offers only the clients section and marks the platform', async () => {
    await setUp();

    const links = Array.from(element.querySelectorAll('.rl-nav-link'), (link) =>
      link.textContent?.trim(),
    );
    expect(links).toEqual(['Clientes']);
    expect(element.querySelector('a[aria-current="page"]')?.textContent).toContain('Clientes');
    expect(element.querySelector('.rl-logo-caption')?.textContent).toContain('Plataforma');
    expect(element.querySelector('.rl-env-chip')?.textContent).toContain('Plataforma');
  });

  it('signs out from the account menu and goes to the login page', async () => {
    await setUp();
    const http = TestBed.inject(HttpTestingController);

    (element.querySelector('button.rl-user-btn') as HTMLButtonElement).click();
    fixture.detectChanges();
    const overlay = document.querySelector('.cdk-overlay-container') as HTMLElement;
    expect(overlay.textContent).toContain('admin@relay.test');
    const signOut = Array.from(
      overlay.querySelectorAll<HTMLButtonElement>('[role="menuitem"]'),
    ).find((item) => item.textContent?.includes('Salir'));
    signOut?.click();

    http.expectOne({ method: 'DELETE', url: '/api/platform/session' }).flush(null);
    await fixture.whenStable();

    expect(TestBed.inject(AuthState).isLoggedIn()).toBe(false);
    expect(router.url).toBe('/ingresar');
  });
});
