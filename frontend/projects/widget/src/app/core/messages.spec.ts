import { describe, expect, it } from 'vitest';
import { VisitorMessage } from '../api/models';
import { lastMemberName, lastMessageId, mergeMessages } from './messages';

function message(
  id: string,
  senderType: VisitorMessage['senderType'],
  senderName: string | null = null,
): VisitorMessage {
  return {
    id,
    conversationId: 'c-1',
    senderType,
    senderName,
    body: `texto ${id}`,
    createdAt: '2026-10-17T10:00:00Z',
  };
}

describe('mergeMessages', () => {
  it('drops the messages already in the list and keeps the order by id', () => {
    const current = [message('m-1', 'CONTACT'), message('m-2', 'MEMBER', 'Lucía')];
    const incoming = [message('m-2', 'MEMBER', 'Lucía'), message('m-3', 'CONTACT')];

    const merged = mergeMessages(current, incoming);

    expect(merged.map((m) => m.id)).toEqual(['m-1', 'm-2', 'm-3']);
  });

  it('keeps the first copy of a duplicated message', () => {
    const first = message('m-1', 'MEMBER', 'Lucía');
    const copy = { ...message('m-1', 'MEMBER', 'Otra'), body: 'otra copia' };

    const merged = mergeMessages([first], [copy]);

    expect(merged).toEqual([first]);
  });
});

describe('message helpers', () => {
  it('returns the last id and the name of the last member message', () => {
    const messages = [
      message('m-1', 'MEMBER', 'Lucía'),
      message('m-2', 'CONTACT'),
      message('m-3', 'SYSTEM'),
    ];

    expect(lastMessageId(messages)).toBe('m-3');
    expect(lastMemberName(messages)).toBe('Lucía');
    expect(lastMessageId([])).toBeNull();
    expect(lastMemberName([message('m-1', 'CONTACT')])).toBeNull();
  });
});
