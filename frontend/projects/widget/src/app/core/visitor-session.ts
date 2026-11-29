import { Injectable } from '@angular/core';
import { TokenStorage, createTokenStorage } from './token-storage';

/** The visitor token of the channel shown in this page. */
@Injectable({ providedIn: 'root' })
export class VisitorSession {
  private tokens: TokenStorage | null = null;

  open(publicKey: string): void {
    this.tokens = createTokenStorage(publicKey);
  }

  token(): string | null {
    return this.tokens?.read() ?? null;
  }

  save(token: string): void {
    this.tokens?.write(token);
  }

  forget(): void {
    this.tokens?.clear();
  }
}
