import { describe, expect, it } from 'vitest';
import { message, conversation } from '../testing/inbox-fixtures';
import {
  actionLabel,
  assigneeRoleLabel,
  contactDetailsOf,
  contactNameOf,
  conversationActions,
  dayLabel,
  matchesTab,
  mergeMessages,
  replyLockReason,
  statusLabel,
  toneFor,
  urgencyOf,
  statusBadgeTone,
  waitingLabel,
  withDayLabels,
} from './inbox-rules';

// Local dates, so the labels do not depend on the time zone of the machine running the tests.
const NOW = new Date(2026, 9, 17, 15, 0).getTime();

describe('inbox rules', () => {
  it('names the contact by name, then email, then "Visitante"', () => {
    expect(contactNameOf(conversation())).toBe('Camila Rojas');
    expect(
      contactNameOf(
        conversation({ contact: { id: 'c', name: null, email: 'ana@mail.cl', rut: null } }),
      ),
    ).toBe('ana@mail.cl');
    expect(
      contactNameOf(conversation({ contact: { id: 'c', name: ' ', email: null, rut: null } })),
    ).toBe('Visitante');
  });

  it('shows the email and the RUT in the header, but not an email that already is the name', () => {
    const named = conversation({
      contact: { id: 'c', name: 'Camila', email: 'camila@mail.cl', rut: '12.345.678-9' },
    });
    expect(contactDetailsOf(named)).toBe('camila@mail.cl · RUT 12.345.678-9');

    const emailOnly = conversation({
      contact: { id: 'c', name: null, email: 'camila@mail.cl', rut: null },
    });
    expect(contactDetailsOf(emailOnly)).toBe('');
  });

  it('says who holds an assigned conversation', () => {
    const mine = conversation({
      status: 'ASSIGNED',
      assignedMemberId: 'member-ana',
      assignedMemberName: 'Ana Pérez',
    });
    const others = conversation({
      status: 'ASSIGNED',
      assignedMemberId: 'member-luis',
      assignedMemberName: 'Luis Soto',
    });

    expect(statusLabel(mine, 'member-ana')).toBe('Tomada por ti');
    expect(statusLabel(others, 'member-ana')).toBe('Tomada por Luis Soto');
    expect(statusLabel(conversation(), 'member-ana')).toBe('No tomada');
  });

  it('locks the reply box for closed conversations and for an agent without the conversation', () => {
    const others = conversation({ status: 'ASSIGNED', assignedMemberId: 'member-luis' });

    expect(replyLockReason(conversation({ status: 'CLOSED' }), 'OWNER', 'member-ana')).toBe(
      'Esta conversación está cerrada.',
    );
    expect(replyLockReason(others, 'AGENT', 'member-ana')).toBe(
      'Esta conversación la atiende otra persona.',
    );
    expect(replyLockReason(others, 'OWNER', 'member-ana')).toBeNull();
    expect(replyLockReason(conversation(), 'AGENT', 'member-ana')).toBeNull();
    expect(replyLockReason(null, 'AGENT', 'member-ana')).toBeNull();
  });

  it('counts the waiting time in minutes', () => {
    const created = conversation({ createdAt: new Date(NOW - 3 * 60_000).toISOString() });
    expect(waitingLabel(created, NOW)).toBe('3 min');
    expect(
      waitingLabel(conversation({ createdAt: new Date(NOW - 20_000).toISOString() }), NOW),
    ).toBe('menos de 1 min');
  });

  it('labels the days Hoy, Ayer and dd-MM', () => {
    expect(dayLabel(new Date(2026, 9, 17, 9).toISOString(), NOW)).toBe('Hoy');
    expect(dayLabel(new Date(2026, 9, 16, 23).toISOString(), NOW)).toBe('Ayer');
    expect(dayLabel(new Date(2026, 8, 3, 10).toISOString(), NOW)).toBe('03-09');
  });

  it('puts a day label only at the first message of each day', () => {
    const messages = [
      message({ id: 'a', createdAt: new Date(2026, 9, 16, 22).toISOString() }),
      message({ id: 'b', createdAt: new Date(2026, 9, 17, 9).toISOString() }),
      message({ id: 'c', createdAt: new Date(2026, 9, 17, 9, 5).toISOString() }),
    ];

    expect(withDayLabels(messages, NOW).map((row) => row.day)).toEqual(['Ayer', 'Hoy', null]);
  });

  it('merges messages without duplicates, in creation order', () => {
    const merged = mergeMessages(
      [message({ id: 'm2', createdAt: '2026-10-17T10:00:00Z' })],
      [
        message({ id: 'm1', createdAt: '2026-10-17T09:00:00Z' }),
        message({ id: 'm2', createdAt: '2026-10-17T10:00:00Z', body: 'otra copia' }),
      ],
    );

    expect(merged.map((m) => m.id)).toEqual(['m1', 'm2']);
    expect(merged[1]?.body).toBe('Hola, necesito ayuda con mi pedido.');
  });

  it('keeps the tone of a site or an area stable', () => {
    expect(toneFor('t-ventas')).toBe(toneFor('t-ventas'));
  });

  describe('queue actions', () => {
    const me = 'member-ana';
    const takenByMe = conversation({
      status: 'ASSIGNED',
      assignedMemberId: me,
      assignedMemberName: 'Ana Pérez',
    });
    const takenByLuis = conversation({
      status: 'ASSIGNED',
      assignedMemberId: 'member-luis',
      assignedMemberName: 'Luis Soto',
    });

    it('offers Tomar to everyone on a waiting conversation, and assign and close to owners and admins', () => {
      expect(conversationActions(conversation(), 'AGENT', me)).toEqual(['take']);
      expect(conversationActions(conversation(), 'ADMIN', me)).toEqual([
        'take',
        'reassign',
        'close',
      ]);
      expect(conversationActions(conversation(), 'OWNER', me)).toEqual([
        'take',
        'reassign',
        'close',
      ]);
    });

    it('lets the assignee release, reassign and close their own conversation, whatever the role', () => {
      for (const role of ['AGENT', 'ADMIN', 'OWNER'] as const) {
        expect(conversationActions(takenByMe, role, me)).toEqual(['release', 'reassign', 'close']);
      }
    });

    it('lets owners and admins release, reassign and close a conversation taken by someone else', () => {
      expect(conversationActions(takenByLuis, 'OWNER', me)).toEqual([
        'release',
        'reassign',
        'close',
      ]);
      expect(conversationActions(takenByLuis, 'ADMIN', me)).toEqual([
        'release',
        'reassign',
        'close',
      ]);
    });

    it('offers an agent nothing on a conversation taken by someone else', () => {
      expect(conversationActions(takenByLuis, 'AGENT', me)).toEqual([]);
    });

    it('offers nothing on a closed conversation, nor without a role', () => {
      const closed = conversation({
        status: 'CLOSED',
        assignedMemberId: me,
        assignedMemberName: 'Ana Pérez',
        closedAt: '2026-10-17T16:00:00Z',
      });
      expect(conversationActions(closed, 'OWNER', me)).toEqual([]);
      expect(conversationActions(closed, 'AGENT', me)).toEqual([]);
      expect(conversationActions(conversation(), null, me)).toEqual([]);
      expect(conversationActions(takenByMe, null, me)).toEqual([]);
    });

    it('names reassign as Asignar while waiting and Reasignar once taken', () => {
      expect(actionLabel('take', 'WAITING')).toBe('Tomar');
      expect(actionLabel('release', 'ASSIGNED')).toBe('Liberar');
      expect(actionLabel('reassign', 'WAITING')).toBe('Asignar');
      expect(actionLabel('reassign', 'ASSIGNED')).toBe('Reasignar');
      expect(actionLabel('close', 'ASSIGNED')).toBe('Cerrar');
    });

    it('names the roles of the assignees in Spanish', () => {
      expect(assigneeRoleLabel('OWNER')).toBe('Propietario');
      expect(assigneeRoleLabel('ADMIN')).toBe('Administrador');
      expect(assigneeRoleLabel('AGENT')).toBe('Ejecutivo');
    });
  });

  describe('urgencyOf', () => {
    const now = Date.parse('2026-10-18T12:00:00Z');
    const since = (minutes: number) =>
      conversation({ createdAt: new Date(now - minutes * 60_000).toISOString() });

    it('marks the wait as fine, long or late at 5 and 15 minutes', () => {
      expect([since(2), since(5), since(14), since(15)].map((c) => urgencyOf(c, now))).toEqual([
        'ok',
        'warn',
        'warn',
        'late',
      ]);
    });

    it('has no urgency once someone took the conversation', () => {
      expect(
        urgencyOf(conversation({ status: 'ASSIGNED', createdAt: new Date(0).toISOString() }), now),
      ).toBeNull();
    });
  });

  describe('statusBadgeTone', () => {
    it('tells the member own conversations from the rest', () => {
      const mine = conversation({ status: 'ASSIGNED', assignedMemberId: 'm-1' });
      expect(statusBadgeTone(mine, 'm-1')).toBe('info');
      expect(statusBadgeTone(mine, 'm-2')).toBe('neutral');
      expect(statusBadgeTone(conversation({ status: 'WAITING' }), 'm-1')).toBe('warning');
    });
  });

  describe('conversations the assistant attends', () => {
    const ai = conversation({ status: 'AI' });

    it('names the status and tones it as info', () => {
      expect(statusLabel(ai, 'member-ana')).toBe('Atiende la IA');
      expect(statusBadgeTone(ai, 'member-ana')).toBe('info');
    });

    it('lists it in its own tab, apart from the waiting ones', () => {
      expect(matchesTab(ai, 'ai', 'member-ana')).toBe(true);
      expect(matchesTab(ai, 'waiting', 'member-ana')).toBe(false);
      expect(matchesTab(conversation(), 'ai', 'member-ana')).toBe(false);
    });

    it('lets everyone take it, and owners and admins also close it', () => {
      expect(conversationActions(ai, 'AGENT', 'member-ana')).toEqual(['take']);
      expect(conversationActions(ai, 'ADMIN', 'member-ana')).toEqual(['take', 'close']);
      expect(conversationActions(ai, 'OWNER', 'member-ana')).toEqual(['take', 'close']);
    });

    it('does not lock the reply box: replying takes it', () => {
      expect(replyLockReason(ai, 'AGENT', 'member-ana')).toBeNull();
    });
  });
});
