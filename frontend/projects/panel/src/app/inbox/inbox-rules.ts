import type { RlBadgeTone, RlTone } from '@relay/shared';
import {
  ConversationStatus,
  ConversationView as Conversation,
  MessageView,
  Role,
} from '../api/models';
import { InboxTab } from './inbox.models';

export const UNKNOWN_CONTACT_NAME = 'Visitante';

const MINUTE_MS = 60_000;
const DAY_MS = 24 * 60 * 60 * 1000;
const TONES: readonly RlTone[] = ['peach', 'blue', 'green'];

/** A message row with the day label that starts a new day group. */
export interface MessageRow {
  readonly message: MessageView;
  /** "Hoy", "Ayer" or "dd-MM" at the first message of a day; null otherwise. */
  readonly day: string | null;
}

/** A tone that stays the same for the same id, so sites and areas keep their color. */
export function toneFor(id: string): RlTone {
  let hash = 0;
  for (let i = 0; i < id.length; i++) {
    hash = (hash * 31 + id.charCodeAt(i)) % 1_000_003;
  }
  return TONES[hash % TONES.length] ?? 'neutral';
}

/** Name shown for the contact: the name, then the email, then "Visitante". */
export function contactNameOf(conversation: Conversation): string {
  const { name, email } = conversation.contact;
  return name?.trim() || email?.trim() || UNKNOWN_CONTACT_NAME;
}

/** Email and RUT for the header. The email is left out when it already is the name. */
export function contactDetailsOf(conversation: Conversation): string {
  const { name, email, rut } = conversation.contact;
  const parts = [name?.trim() ? email?.trim() : null, rut?.trim() ? `RUT ${rut.trim()}` : null];
  return parts.filter((part): part is string => !!part).join(' · ');
}

export function isAssignedTo(conversation: Conversation, memberId: string | null): boolean {
  return (
    conversation.status === 'ASSIGNED' &&
    conversation.assignedMemberId !== null &&
    conversation.assignedMemberId === memberId
  );
}

/**
 * Whether a member's list keeps the conversation. Closed ones leave for everyone; an agent also
 * loses the ones taken by somebody else, while owners and admins keep seeing every open one.
 */
export function staysInList(
  conversation: Conversation,
  role: Role | null,
  memberId: string | null,
): boolean {
  if (conversation.status === 'CLOSED') {
    return false;
  }
  return !(
    role === 'AGENT' &&
    conversation.status === 'ASSIGNED' &&
    conversation.assignedMemberId !== memberId
  );
}

export function matchesTab(
  conversation: Conversation,
  tab: InboxTab,
  memberId: string | null,
): boolean {
  switch (tab) {
    case 'waiting':
      return conversation.status === 'WAITING';
    case 'ai':
      return conversation.status === 'AI';
    case 'mine':
      return isAssignedTo(conversation, memberId);
    case 'all':
      return true;
  }
}

/** `query` must already be trimmed and lowercased. */
export function matchesQuery(conversation: Conversation, query: string): boolean {
  return [
    contactNameOf(conversation),
    conversation.contact.email ?? '',
    conversation.lastMessage?.body ?? '',
  ].some((text) => text.toLocaleLowerCase('es').includes(query));
}

export function statusLabel(conversation: Conversation, memberId: string | null): string {
  switch (conversation.status) {
    case 'WAITING':
      return 'No tomada';
    case 'AI':
      return 'Atiende la IA';
    case 'CLOSED':
      return 'Cerrada';
    case 'ASSIGNED':
      if (isAssignedTo(conversation, memberId)) {
        return 'Tomada por ti';
      }
      return conversation.assignedMemberName
        ? `Tomada por ${conversation.assignedMemberName}`
        : 'Tomada';
  }
}

/** Badge tone of the status: waiting stands out, the member's own conversations read as "info". */
export function statusBadgeTone(conversation: Conversation, memberId: string | null): RlBadgeTone {
  switch (conversation.status) {
    case 'WAITING':
      return 'warning';
    case 'AI':
      return 'info';
    case 'ASSIGNED':
      return isAssignedTo(conversation, memberId) ? 'info' : 'neutral';
    case 'CLOSED':
      return 'neutral';
  }
}

/** How long the queue has waited for a member: under 5 minutes, under 15, or late. */
export type Urgency = 'ok' | 'warn' | 'late';

export function urgencyOf(conversation: Conversation, now: number): Urgency | null {
  if (conversation.status !== 'WAITING') {
    return null;
  }
  const minutes = (now - Date.parse(conversation.createdAt)) / MINUTE_MS;
  return minutes < 5 ? 'ok' : minutes < 15 ? 'warn' : 'late';
}

/** The queue actions of the header. */
export type ConversationAction = 'take' | 'release' | 'reassign' | 'close';

/** Owners and admins manage every open conversation; agents only their own. */
function managesQueue(role: Role | null): boolean {
  return role === 'OWNER' || role === 'ADMIN';
}

/**
 * The queue actions the member may run on a conversation, in the order the header shows them.
 * Closed conversations take none.
 */
export function conversationActions(
  conversation: Conversation,
  role: Role | null,
  memberId: string | null,
): readonly ConversationAction[] {
  if (role === null) {
    return [];
  }
  switch (conversation.status) {
    case 'CLOSED':
      return [];
    case 'WAITING':
      return managesQueue(role) ? ['take', 'reassign', 'close'] : ['take'];
    // The assistant attends it until someone takes it, so there is no one to reassign it from
    case 'AI':
      return managesQueue(role) ? ['take', 'close'] : ['take'];
    case 'ASSIGNED':
      return isAssignedTo(conversation, memberId) || managesQueue(role)
        ? ['release', 'reassign', 'close']
        : [];
  }
}

export function actionLabel(action: ConversationAction, status: ConversationStatus): string {
  switch (action) {
    case 'take':
      return 'Tomar';
    case 'release':
      return 'Liberar';
    case 'reassign':
      return status === 'WAITING' ? 'Asignar' : 'Reasignar';
    case 'close':
      return 'Cerrar';
  }
}

/** Role names for the people a conversation can be given to. */
export function assigneeRoleLabel(role: Role): string {
  switch (role) {
    case 'OWNER':
      return 'Propietario';
    case 'ADMIN':
      return 'Administrador';
    case 'AGENT':
      return 'Ejecutivo';
  }
}

/** Why the composer is locked, or null when the member can reply. */
export function replyLockReason(
  conversation: Conversation | null,
  role: Role | null,
  memberId: string | null,
): string | null {
  if (!conversation) {
    return null;
  }
  if (conversation.status === 'CLOSED') {
    return 'Esta conversación está cerrada.';
  }
  if (
    role === 'AGENT' &&
    !isAssignedTo(conversation, memberId) &&
    conversation.status === 'ASSIGNED'
  ) {
    return 'Esta conversación la atiende otra persona.';
  }
  return null;
}

/** Minutes since the conversation entered the queue, in words. */
export function waitingLabel(conversation: Conversation, now: number): string {
  const minutes = Math.floor((now - Date.parse(conversation.createdAt)) / MINUTE_MS);
  return minutes < 1 ? 'menos de 1 min' : `${minutes} min`;
}

const pad = (value: number): string => String(value).padStart(2, '0');

/** Local time as HH:mm. */
export function timeOfDayLabel(iso: string): string {
  const date = new Date(iso);
  return `${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function startOfDay(date: Date): number {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
}

/** "Hoy", "Ayer", or dd-MM (with the year when it is not the current one). */
export function dayLabel(iso: string, now: number): string {
  const date = new Date(iso);
  const today = new Date(now);
  const days = Math.round((startOfDay(today) - startOfDay(date)) / DAY_MS);
  if (days === 0) {
    return 'Hoy';
  }
  if (days === 1) {
    return 'Ayer';
  }
  const base = `${pad(date.getDate())}-${pad(date.getMonth() + 1)}`;
  return date.getFullYear() === today.getFullYear() ? base : `${base}-${date.getFullYear()}`;
}

/** The time of the last activity in the list: HH:mm today, otherwise the day label. */
export function listTimeLabel(iso: string, now: number): string {
  const day = dayLabel(iso, now);
  return day === 'Hoy' ? timeOfDayLabel(iso) : day;
}

export function byActivityDesc(a: Conversation, b: Conversation): number {
  return Date.parse(b.lastMessageAt) - Date.parse(a.lastMessageAt);
}

/** Merges messages by id (the first copy wins) and keeps them in creation order. */
export function mergeMessages(
  current: readonly MessageView[],
  incoming: readonly MessageView[],
): MessageView[] {
  const byId = new Map<string, MessageView>();
  for (const message of [...current, ...incoming]) {
    if (!byId.has(message.id)) {
      byId.set(message.id, message);
    }
  }
  return [...byId.values()].sort(
    (a, b) => Date.parse(a.createdAt) - Date.parse(b.createdAt) || a.id.localeCompare(b.id),
  );
}

function localDayKey(iso: string): string {
  const date = new Date(iso);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** Adds the day label to the first message of each day. */
export function withDayLabels(messages: readonly MessageView[], now: number): MessageRow[] {
  return messages.map((message, index) => {
    const previous = messages[index - 1];
    const startsDay =
      !previous || localDayKey(previous.createdAt) !== localDayKey(message.createdAt);
    return { message, day: startsDay ? dayLabel(message.createdAt, now) : null };
  });
}

export function isFromContact(message: MessageView): boolean {
  return message.senderType === 'CONTACT';
}
