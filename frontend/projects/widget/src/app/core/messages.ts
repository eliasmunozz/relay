import { VisitorMessage } from '../api/models';

/**
 * Adds the incoming messages that are not in the list yet and returns them in order. Ids are UUIDv7, so sorting by id
 * is sorting by creation time. Dedupes by id: a message can arrive both from the REST catch-up and from the socket.
 */
export function mergeMessages(
  current: readonly VisitorMessage[],
  incoming: readonly VisitorMessage[],
): VisitorMessage[] {
  const byId = new Map<string, VisitorMessage>();
  for (const message of current) {
    byId.set(message.id, message);
  }
  for (const message of incoming) {
    if (!byId.has(message.id)) {
      byId.set(message.id, message);
    }
  }
  return [...byId.values()].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0));
}

export function lastMessageId(messages: readonly VisitorMessage[]): string | null {
  return messages.length === 0 ? null : messages[messages.length - 1].id;
}

export function lastMemberMessage(messages: readonly VisitorMessage[]): VisitorMessage | null {
  for (let i = messages.length - 1; i >= 0; i--) {
    if (messages[i].senderType === 'MEMBER') {
      return messages[i];
    }
  }
  return null;
}

export function lastMemberName(messages: readonly VisitorMessage[]): string | null {
  return lastMemberMessage(messages)?.senderName ?? null;
}

/** The name the assistant shows on its newest message; null before its first reply. */
export function lastAssistantName(messages: readonly VisitorMessage[]): string | null {
  for (let i = messages.length - 1; i >= 0; i--) {
    if (messages[i].senderType === 'AI') {
      return messages[i].senderName;
    }
  }
  return null;
}

/** HH:mm in Chilean Spanish, in the visitor's time zone. */
export function formatTime(iso: string): string {
  return new Intl.DateTimeFormat('es-CL', {
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).format(new Date(iso));
}
