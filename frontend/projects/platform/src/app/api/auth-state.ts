import { Injectable, computed, inject, signal } from '@angular/core';
import { catchError, firstValueFrom, of } from 'rxjs';
import { PlatformApi } from './platform-api';

@Injectable({ providedIn: 'root' })
export class AuthState {
  private readonly api = inject(PlatformApi);
  private readonly currentEmail = signal<string | null>(null);

  readonly email = this.currentEmail.asReadonly();
  readonly isLoggedIn = computed(() => this.currentEmail() !== null);

  /** Asks the server for the current session. Never rejects: a failure means "not logged in". */
  restore(): Promise<void> {
    return firstValueFrom(this.api.session().pipe(catchError(() => of(null)))).then((session) => {
      this.currentEmail.set(session?.email ?? null);
    });
  }

  setSession(email: string): void {
    this.currentEmail.set(email);
  }

  clear(): void {
    this.currentEmail.set(null);
  }
}
