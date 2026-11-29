import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { message } from '../testing/inbox-fixtures';
import { MessageBubble } from './message-bubble';

describe('MessageBubble', () => {
  let element: HTMLElement;

  beforeEach(() => {
    const fixture = TestBed.createComponent(MessageBubble);
    fixture.componentRef.setInput(
      'message',
      message({
        senderType: 'AI',
        senderName: 'Relay Bot',
        body: '<img src="x"> Tu pedido sale mañana.',
      }),
    );
    fixture.detectChanges();
    element = fixture.nativeElement as HTMLElement;
  });

  it('shows an assistant message on the members side, with its name and the IA tag', () => {
    expect(element.querySelector('.msg')?.classList.contains('agent')).toBe(true);
    expect(element.querySelector('.msg.ai')).not.toBeNull();
    expect(element.querySelector('.meta')?.textContent).toContain('Relay Bot');
    expect(element.querySelector('rl-tag')?.textContent?.trim()).toBe('IA');
  });

  it('shows the body as plain text, never as markup', () => {
    expect(element.querySelector('.bubble')?.textContent).toContain(
      '<img src="x"> Tu pedido sale mañana.',
    );
    expect(element.querySelector('img')).toBeNull();
  });
});
