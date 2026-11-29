import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { LucideCopy } from '@lucide/angular';
import { RlAlert, RlButton, RlControl } from '@relay/shared';

const COPIED_FEEDBACK_MS = 2000;

/** Read-only invitation link with a copy button. */
@Component({
  selector: 'rl-invitation-link',
  templateUrl: './invitation-link.html',
  styleUrl: './invitation-link.css',
  imports: [LucideCopy, RlAlert, RlButton, RlControl],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InvitationLink {
  readonly link = input.required<string>();
  readonly inputId = input.required<string>();

  protected readonly copied = signal(false);
  protected readonly copyFailed = signal(false);
  private resetTimer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.resetTimer));
  }

  protected async copy(): Promise<void> {
    this.copyFailed.set(false);
    try {
      await navigator.clipboard.writeText(this.link());
      this.copied.set(true);
      clearTimeout(this.resetTimer);
      this.resetTimer = setTimeout(() => this.copied.set(false), COPIED_FEEDBACK_MS);
    } catch {
      this.copied.set(false);
      this.copyFailed.set(true);
    }
  }
}
