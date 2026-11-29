import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { conversation } from '../testing/inbox-fixtures';
import { oneCompanyStructure } from '../testing/structure-fixtures';
import { ConversationList } from './conversation-list';
import { InboxStore } from './inbox.store';

describe('ConversationList', () => {
  let store: InboxStore;
  let element: HTMLElement;
  let fixture: ComponentFixture<ConversationList>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: PanelApi, useValue: {} },
        { provide: RealtimeClient, useValue: {} },
      ],
    });
    store = TestBed.inject(InboxStore);
    store.structure.set(oneCompanyStructure());
    store.status.set('ready');
    store.conversations.set([
      conversation({ id: 'c-wait', status: 'WAITING' }),
      conversation({
        id: 'c-ai',
        status: 'AI',
        contact: { id: 'contact-ai', name: 'Lucía Mena', email: null, rut: null },
      }),
    ]);
    fixture = TestBed.createComponent(ConversationList);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  afterEach(() => TestBed.resetTestingModule());

  function tabs(): HTMLButtonElement[] {
    return Array.from(element.querySelectorAll<HTMLButtonElement>('button[role="tab"]'));
  }

  function tabNamed(label: string): HTMLButtonElement {
    const tab = tabs().find((item) => item.textContent?.includes(label));
    if (!tab) {
      throw new Error(`Missing tab ${label}`);
    }
    return tab;
  }

  function listedNames(): string[] {
    return Array.from(element.querySelectorAll('rl-conversation-list-item .name'), (name) =>
      name.textContent?.trim(),
    );
  }

  it('offers a Con IA tab with the count of the conversations the assistant attends', () => {
    expect(tabs().map((tab) => tab.querySelector('span')?.textContent?.trim())).toEqual([
      'No tomadas',
      'Con IA',
      'Mis chats',
      'Todas',
    ]);
    expect(tabNamed('Con IA').querySelector('rl-count')?.textContent?.trim()).toBe('1');
    expect(tabNamed('No tomadas').querySelector('rl-count')?.textContent?.trim()).toBe('1');
  });

  it('lists only the conversations the assistant attends in the Con IA tab', () => {
    // The default tab is "No tomadas": the assistant's conversations are not there
    expect(listedNames()).toEqual(['Camila Rojas']);

    tabNamed('Con IA').click();
    fixture.detectChanges();

    expect(store.tab()).toBe('ai');
    expect(listedNames()).toEqual(['Lucía Mena']);
    expect(tabNamed('Con IA').getAttribute('aria-selected')).toBe('true');
  });

  it('keeps the waiting tab to the conversations nobody has taken, without the assistant ones', () => {
    tabNamed('No tomadas').click();
    fixture.detectChanges();

    expect(listedNames()).toEqual(['Camila Rojas']);
  });
});
