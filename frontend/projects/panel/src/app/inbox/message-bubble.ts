import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RlTag } from '@relay/shared';
import { MessageView } from '../api/models';
import { timeOfDayLabel } from './inbox-rules';

@Component({
  selector: 'rl-message-bubble',
  imports: [RlTag],
  templateUrl: './message-bubble.html',
  styleUrl: './message-bubble.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MessageBubble {
  readonly message = input.required<MessageView>();

  protected readonly time = computed(() => timeOfDayLabel(this.message().createdAt));
}
