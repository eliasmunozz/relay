import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { ConversationView } from '../api/models';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { conversation } from '../testing/inbox-fixtures';
import { oneCompanyStructure } from '../testing/structure-fixtures';
import { ConversationListItem } from './conversation-list-item';
import { InboxStore } from './inbox.store';

describe('ConversationListItem', () => {
  let fixture: ComponentFixture<ConversationListItem>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: PanelApi, useValue: {} },
        { provide: RealtimeClient, useValue: {} },
      ],
    });
    TestBed.inject(InboxStore).structure.set(oneCompanyStructure());
  });

  afterEach(() => TestBed.resetTestingModule());

  function render(item: ConversationView): HTMLElement {
    fixture = TestBed.createComponent(ConversationListItem);
    fixture.componentRef.setInput('conversation', item);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  function tags(element: HTMLElement): string[] {
    return Array.from(element.querySelectorAll('rl-tag'), (tag) => tag.textContent?.trim() ?? '');
  }

  it('tags a conversation the assistant attends with IA, and says so in the wait', () => {
    const element = render(conversation({ status: 'AI' }));

    expect(tags(element)).toContain('IA');
    expect(element.querySelector('rl-tag[data-tone="blue"]')?.textContent?.trim()).toBe('IA');
    expect(element.querySelector('.wait')?.textContent).toContain('Atiende la IA');
    expect(element.querySelector('rl-badge')).toBeNull();
  });

  it('shows no IA tag on a waiting conversation', () => {
    const element = render(conversation({ status: 'WAITING' }));

    expect(tags(element)).not.toContain('IA');
    expect(element.querySelector('rl-badge')).toBeNull();
    expect(element.querySelector('.wait')?.textContent).toContain('No tomada');
  });
});
