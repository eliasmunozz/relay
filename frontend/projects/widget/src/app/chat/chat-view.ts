import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { VisitorMessage } from '../api/models';
import { formatTime } from '../core/messages';
import { MESSAGE_MAX_LENGTH } from '../core/validation';
import { WidgetStore } from './widget-store';

/** The counter appears when fewer characters than this remain. */
const COUNTER_THRESHOLD = 200;

@Component({
  selector: 'rl-chat-view',
  templateUrl: './chat-view.html',
  styleUrl: './chat-view.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChatView {
  protected readonly store = inject(WidgetStore);
  protected readonly maxLength = MESSAGE_MAX_LENGTH;
  protected readonly text = signal('');
  protected readonly remaining = computed(() => MESSAGE_MAX_LENGTH - this.text().length);
  protected readonly showCounter = computed(() => this.remaining() <= COUNTER_THRESHOLD);
  /** The "escribiendo…" line: only while the assistant attends, so a stale event never shows it elsewhere. */
  protected readonly showTyping = computed(
    () => this.store.isAiAttending() && this.store.assistantTyping(),
  );
  protected readonly typingText = computed(
    () => `${this.store.assistantName() ?? 'relAI'} está escribiendo…`,
  );
  protected readonly statusLine = computed(() => {
    switch (this.store.status()) {
      case 'AI':
        return 'Asistente IA';
      case 'WAITING':
        return this.store.waitingText();
      case 'ASSIGNED': {
        const name = this.store.assigneeName();
        return name ? `${name} te está atendiendo` : 'Un ejecutivo te está atendiendo';
      }
      case 'CLOSED':
        return 'Conversación cerrada. Escribe para retomarla.';
      default:
        return '';
    }
  });

  private readonly injector = inject(Injector);
  private readonly composer = viewChild.required<ElementRef<HTMLTextAreaElement>>('composer');
  private readonly log = viewChild.required<ElementRef<HTMLElement>>('log');

  constructor() {
    afterNextRender(
      () => {
        if (this.store.openedFromStart()) {
          this.composer().nativeElement.focus();
        }
      },
      { injector: this.injector },
    );
    // Keeps the newest message in view when messages arrive.
    effect(() => {
      this.store.messages();
      afterNextRender(
        () => {
          const log = this.log().nativeElement;
          log.scrollTop = log.scrollHeight;
        },
        { injector: this.injector },
      );
    });
  }

  protected authorOf(message: VisitorMessage): string {
    switch (message.senderType) {
      case 'CONTACT':
        return 'Tú';
      case 'AI':
        return message.senderName ?? 'relAI';
      default:
        return message.senderName ?? 'Ejecutivo';
    }
  }

  protected requestPerson(): void {
    void this.store.requestPerson();
  }

  protected timeOf(message: VisitorMessage): string {
    return formatTime(message.createdAt);
  }

  protected valueOf(event: Event): string {
    return (event.target as HTMLTextAreaElement).value;
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
      event.preventDefault();
      void this.submit(event);
    }
  }

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (await this.store.send(this.text())) {
      this.text.set('');
    }
  }
}
