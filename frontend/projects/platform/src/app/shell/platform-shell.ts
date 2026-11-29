import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { LucideBuilding2, LucideChevronDown, LucideLogOut, LucideShield } from '@lucide/angular';
import { RL_MENU, RlAvatar, RlShell, RlShellTools } from '@relay/shared';
import { finalize } from 'rxjs';
import { AuthState } from '../api/auth-state';
import { PlatformApi } from '../api/platform-api';

/** Layout of the signed-in platform routes: the same shell as the panel, with its own menu. */
@Component({
  selector: 'rl-platform-shell',
  imports: [
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    RlShell,
    RlShellTools,
    RlAvatar,
    RL_MENU,
    LucideBuilding2,
    LucideChevronDown,
    LucideLogOut,
    LucideShield,
  ],
  template: `
    <rl-shell homeLink="/organizaciones" caption="Plataforma">
      <a
        rlShellNav
        class="rl-nav-link"
        routerLink="/organizaciones"
        routerLinkActive
        ariaCurrentWhenActive="page"
      >
        <svg lucideBuilding2 aria-hidden="true"></svg>
        <span>Clientes</span>
      </a>

      <ng-template rlShellTools>
        <span class="rl-env-chip rl-hide-drawer">
          <svg lucideShield aria-hidden="true"></svg>
          <span>Plataforma</span>
        </span>
        <button
          type="button"
          class="rl-user-btn"
          [rlMenuTrigger]="userMenu"
          rlMenuAlign="end"
          [attr.aria-label]="'Cuenta de ' + email()"
        >
          <rl-avatar [initials]="initials()" size="sm" />
          <svg lucideChevronDown aria-hidden="true"></svg>
        </button>
        <ng-template #userMenu>
          <div rlMenu aria-label="Cuenta">
            <div class="rl-menu-head">
              <b>{{ email() }}</b>
              <span>Administración de Relay</span>
            </div>
            <div class="rl-menu-sep"></div>
            <button
              type="button"
              rlMenuItem
              [rlMenuItemDisabled]="signingOut()"
              (rlMenuItemTriggered)="signOut()"
            >
              <svg lucideLogOut aria-hidden="true"></svg>
              Salir
            </button>
          </div>
        </ng-template>
      </ng-template>

      <router-outlet />
    </rl-shell>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PlatformShell {
  private readonly api = inject(PlatformApi);
  private readonly auth = inject(AuthState);
  private readonly router = inject(Router);

  protected readonly email = computed(() => this.auth.email() ?? '');
  protected readonly initials = computed(
    () => this.email().slice(0, 2).toLocaleUpperCase('es') || '?',
  );
  protected readonly signingOut = signal(false);

  protected signOut(): void {
    if (this.signingOut()) {
      return;
    }
    this.signingOut.set(true);
    // Logout is best effort: the local session ends even if the request fails.
    this.api
      .logout()
      .pipe(
        finalize(() => {
          this.signingOut.set(false);
          this.auth.clear();
          void this.router.navigateByUrl('/ingresar');
        }),
      )
      .subscribe({ error: () => undefined });
  }
}
