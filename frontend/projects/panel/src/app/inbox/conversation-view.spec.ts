import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of } from 'rxjs';
import { beforeEach, describe, expect, it } from 'vitest';
import { ConversationView as Conversation, MessageView } from '../api/models';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { SessionState } from '../api/session-state';
import { conversation, message } from '../testing/inbox-fixtures';
import { panelSession } from '../testing/session-fixtures';
import { InboxStore } from './inbox.store';
import { ConversationView } from './conversation-view';

/** The server answers from a list of conversations; a conversation can be held back to test loading. */
class FakePanelApi {
  readonly conversation = (id: string) => {
    const held = this.held.get(id);
    if (held) {
      return held.asObservable();
    }
    return of(conversation({ id, status: this.aiIds.has(id) ? 'AI' : 'WAITING' }));
  };
  readonly messages = (_id: string, _after?: string) => of<MessageView[]>([message()]);
  readonly markRead = () => of(undefined);
  readonly reply = () => of(message());
  readonly take = (id: string) =>
    of(
      conversation({
        id,
        status: 'ASSIGNED',
        assignedMemberId: 'member-ana',
        assignedMemberName: 'Ana Pérez',
      }),
    );

  readonly held = new Map<string, Subject<Conversation>>();
  /** Conversations the assistant attends. */
  readonly aiIds = new Set<string>();
}

describe('ConversationView', () => {
  let api: FakePanelApi;
  let store: InboxStore;
  let fixture: ComponentFixture<ConversationView>;

  beforeEach(() => {
    api = new FakePanelApi();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: PanelApi, useValue: api },
        { provide: RealtimeClient, useValue: {} },
      ],
    });
    TestBed.inject(SessionState).setSession(panelSession('READY', { role: 'AGENT' }));
    store = TestBed.inject(InboxStore);
    fixture = TestBed.createComponent(ConversationView);
    fixture.detectChanges();
  });

  function backButton(): HTMLButtonElement | null {
    return fixture.nativeElement.querySelector('button[aria-label="Volver a la bandeja"]');
  }

  it('the phone back button deselects the open conversation and shows the placeholder again', () => {
    store.selectConversation('conv-1');
    fixture.detectChanges();
    expect(store.openConversation()?.id).toBe('conv-1');

    backButton()?.click();
    fixture.detectChanges();

    expect(store.selectedConversationId()).toBeNull();
    expect(store.openConversation()).toBeNull();
    expect(store.messages()).toEqual([]);
    expect(fixture.nativeElement.textContent).toContain(
      'Selecciona una conversación para verla aquí.',
    );
  });

  it('the back button also leaves a conversation that is still loading', () => {
    const pending = new Subject<Conversation>();
    api.held.set('conv-2', pending);
    store.selectConversation('conv-2');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Cargando conversación…');

    backButton()?.click();
    fixture.detectChanges();

    expect(store.selectedConversationId()).toBeNull();
    expect(backButton()).toBeNull();
  });

  it('says the assistant attends an AI conversation, and taking it from there stops it', () => {
    api.aiIds.add('conv-ai');
    store.selectConversation('conv-ai');
    fixture.detectChanges();

    const banner = fixture.nativeElement.querySelector('rl-alert[data-tone="info"]');
    expect(banner?.textContent).toContain(
      'La IA está atendiendo esta conversación. Si la tomas o respondes, la IA se detiene.',
    );
    const take = banner?.querySelector('button') as HTMLButtonElement;
    expect(take.textContent?.trim()).toBe('Tomar');

    take.click();
    fixture.detectChanges();

    expect(store.openConversation()?.status).toBe('ASSIGNED');
    expect(fixture.nativeElement.querySelector('rl-alert[data-tone="info"]')).toBeNull();
  });

  it('shows no assistant banner for a waiting conversation', () => {
    store.selectConversation('conv-4');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('rl-alert[data-tone="info"]')).toBeNull();
  });

  it('a conversation that arrives after going back does not reopen the view', () => {
    const pending = new Subject<Conversation>();
    api.held.set('conv-3', pending);
    store.selectConversation('conv-3');
    fixture.detectChanges();
    backButton()?.click();

    pending.next(conversation({ id: 'conv-3' }));
    fixture.detectChanges();

    expect(store.selectedConversationId()).toBeNull();
    expect(store.openConversation()).toBeNull();
  });
});
