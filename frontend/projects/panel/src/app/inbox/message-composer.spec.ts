import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { SessionState } from '../api/session-state';
import { message } from '../testing/inbox-fixtures';
import { panelSession } from '../testing/session-fixtures';
import { MessageComposer } from './message-composer';

describe('MessageComposer', () => {
  let fixture: ComponentFixture<MessageComposer>;
  let element: HTMLElement;
  let reply: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    reply = vi.fn((id: string, body: string) =>
      of(message({ id: 'msg-reply', conversationId: id, senderType: 'MEMBER', body })),
    );
    TestBed.configureTestingModule({
      imports: [MessageComposer],
      providers: [
        provideRouter([]),
        {
          provide: PanelApi,
          useValue: { reply, markRead: vi.fn(() => of(undefined)) },
        },
        {
          provide: RealtimeClient,
          useValue: {
            subscribe: vi.fn(() => () => undefined),
            onReconnect: vi.fn(() => () => undefined),
          },
        },
      ],
    });
    TestBed.inject(SessionState).setSession(panelSession('READY', { role: 'AGENT' }));
    fixture = TestBed.createComponent(MessageComposer);
    fixture.componentRef.setInput('conversationId', 'conv-1');
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  function textarea(): HTMLTextAreaElement {
    const field = element.querySelector<HTMLTextAreaElement>('textarea');
    if (!field) {
      throw new Error('Missing textarea');
    }
    return field;
  }

  function type(text: string): void {
    textarea().value = text;
    textarea().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function press(key: string, shiftKey = false): void {
    textarea().dispatchEvent(
      new KeyboardEvent('keydown', { key, shiftKey, bubbles: true, cancelable: true }),
    );
    fixture.detectChanges();
  }

  it('sends the text on Enter, trimmed, and clears the box', () => {
    type('  Hola, ¿en qué te ayudo?  ');

    press('Enter');

    expect(reply).toHaveBeenCalledWith('conv-1', 'Hola, ¿en qué te ayudo?');
    expect(textarea().value).toBe('');
  });

  it('keeps the line break on Shift+Enter and does not send', () => {
    type('Primera línea');

    press('Enter', true);

    expect(reply).not.toHaveBeenCalled();
    expect(textarea().value).toBe('Primera línea');
  });

  it('does not send an empty or blank text', () => {
    type('   ');

    press('Enter');

    expect(reply).not.toHaveBeenCalled();
  });

  it('shows the server message and keeps the text when the reply fails', () => {
    reply.mockReturnValueOnce(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 400,
            error: { errors: { body: 'Escribe un mensaje.' } },
          }),
      ),
    );
    type('Hola');

    press('Enter');

    expect(element.querySelector('.error')?.textContent).toContain('Escribe un mensaje.');
    expect(textarea().value).toBe('Hola');
  });

  it('shows the counter near the limit', () => {
    type('a'.repeat(3600));

    expect(element.querySelector('.counter')?.textContent).toContain('3600/4000');
  });
});
