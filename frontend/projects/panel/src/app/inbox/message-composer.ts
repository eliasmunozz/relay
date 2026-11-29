import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
} from '@angular/core';
import { LucideSend } from '@lucide/angular';
import { RlButton } from '@relay/shared';
import { fieldErrorsOf } from '../api/problem';
import { InboxStore } from './inbox.store';

/** Limit the server enforces on a reply. */
export const MAX_REPLY_LENGTH = 4000;
/** The counter appears from here on. */
const COUNTER_FROM = 3500;
const SEND_ERROR_MESSAGE = 'No pudimos enviar el mensaje. Inténtalo de nuevo.';

/** The server's message for the body, or the generic one. */
export function replyErrorOf(error: unknown): string {
  return fieldErrorsOf(error, ['body']).body ?? SEND_ERROR_MESSAGE;
}

/**
 * Reply box of the open conversation. Enter sends, Shift+Enter starts a new line. The draft,
 * the sending state and the error belong to one conversation and reset when another one opens.
 */
@Component({
  selector: 'rl-message-composer',
  imports: [RlButton, LucideSend],
  templateUrl: './message-composer.html',
  styleUrl: './message-composer.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MessageComposer {
  private readonly store = inject(InboxStore);

  readonly conversationId = input.required<string>();

  protected readonly maxLength = MAX_REPLY_LENGTH;
  protected readonly draft = linkedSignal({
    source: this.conversationId,
    computation: () => '',
  });
  protected readonly sending = linkedSignal({
    source: this.conversationId,
    computation: () => false,
  });
  protected readonly error = linkedSignal({
    source: this.conversationId,
    computation: (): string | null => null,
  });

  protected readonly counterVisible = computed(() => this.draft().length >= COUNTER_FROM);
  protected readonly canSend = computed(() => !this.sending() && this.draft().trim().length > 0);

  protected onInput(event: Event): void {
    this.draft.set((event.target as HTMLTextAreaElement).value);
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (event.key !== 'Enter' || event.shiftKey || event.isComposing) {
      return;
    }
    event.preventDefault();
    this.send();
  }

  protected send(): void {
    const sent = this.draft();
    const body = sent.trim();
    if (body === '' || this.sending()) {
      return;
    }

    const conversationId = this.conversationId();
    this.sending.set(true);
    this.error.set(null);
    this.store.reply(conversationId, body).subscribe({
      next: () => {
        if (this.conversationId() !== conversationId) {
          return;
        }
        this.sending.set(false);
        // Keeps what the member typed meanwhile.
        if (this.draft() === sent) {
          this.draft.set('');
        }
      },
      error: (failure: unknown) => {
        if (this.conversationId() !== conversationId) {
          return;
        }
        this.sending.set(false);
        this.error.set(replyErrorOf(failure));
      },
    });
  }
}
