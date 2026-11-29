import { ConversationView, MessageView } from '../api/models';

/** A waiting conversation of Tienda Norte, Ventas. */
export function conversation(overrides: Partial<ConversationView> = {}): ConversationView {
  return {
    id: 'conv-1',
    channelId: 'ch-1',
    siteId: 'site-norte',
    teamId: 't-ventas',
    status: 'WAITING',
    assignedMemberId: null,
    assignedMemberName: null,
    contact: { id: 'contact-1', name: 'Camila Rojas', email: null, rut: null },
    lastMessage: null,
    unread: 0,
    lastMessageAt: '2026-10-17T14:52:00Z',
    createdAt: '2026-10-17T14:49:00Z',
    closedAt: null,
    ...overrides,
  };
}

export function message(overrides: Partial<MessageView> = {}): MessageView {
  return {
    id: 'msg-1',
    conversationId: 'conv-1',
    senderType: 'CONTACT',
    senderMemberId: null,
    senderName: 'Camila Rojas',
    body: 'Hola, necesito ayuda con mi pedido.',
    createdAt: '2026-10-17T14:49:00Z',
    ...overrides,
  };
}
