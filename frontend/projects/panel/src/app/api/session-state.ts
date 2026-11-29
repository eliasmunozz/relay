import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, firstValueFrom, of } from 'rxjs';
import { PanelApi } from './panel-api';
import { OrganizationMembership, PanelSession, Role, SessionStep } from './models';

/** Where each session step leads. A missing session leads to login. */
export function pathForStep(step: SessionStep | null): string {
  switch (step) {
    case 'READY':
      return '/bandeja';
    case 'CHANGE_PASSWORD':
      return '/cambiar-contrasena';
    case 'CHOOSE_ORGANIZATION':
    case 'NO_ORGANIZATION':
      return '/organizacion';
    case null:
      return '/ingresar';
  }
}

@Injectable({ providedIn: 'root' })
export class SessionState {
  private readonly api = inject(PanelApi);
  private readonly router = inject(Router);
  private readonly currentSession = signal<PanelSession | null>(null);

  readonly session = this.currentSession.asReadonly();
  readonly step = computed<SessionStep | null>(() => this.currentSession()?.step ?? null);
  readonly user = computed(() => this.currentSession()?.user ?? null);
  readonly organizations = computed<readonly OrganizationMembership[]>(
    () => this.currentSession()?.organizations ?? [],
  );
  readonly current = computed(() => this.currentSession()?.current ?? null);
  readonly role = computed<Role | null>(() => this.current()?.role ?? null);

  /** Asks the server for the current session. Never rejects: a failure means "no session". */
  restore(): Promise<void> {
    return firstValueFrom(this.api.session().pipe(catchError(() => of(null)))).then((session) => {
      this.currentSession.set(session);
    });
  }

  setSession(session: PanelSession): void {
    this.currentSession.set(session);
  }

  clear(): void {
    this.currentSession.set(null);
  }

  /** Ends the server session when possible and always ends the local one. */
  async signOut(): Promise<void> {
    try {
      await firstValueFrom(this.api.logout());
    } catch {
      // Best effort: the local session ends even when the request fails.
    }
    this.clear();
    await this.router.navigateByUrl('/ingresar');
  }
}
