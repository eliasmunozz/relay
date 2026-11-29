import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Assignee, ConversationView, Role } from '../api/models';
import { PanelApi } from '../api/panel-api';
import { RealtimeClient } from '../api/realtime';
import { SessionState } from '../api/session-state';
import { conversation } from '../testing/inbox-fixtures';
import { panelSession } from '../testing/session-fixtures';
import { ReassignDialog } from './reassign-dialog';

const LUIS: Assignee = { memberId: 'member-luis', name: 'Luis Soto', role: 'AGENT' };
const CARMEN: Assignee = { memberId: 'member-carmen', name: 'Carmen Ruiz', role: 'ADMIN' };

class FakePanelApi {
  assignees = vi.fn((_id: string) => of<Assignee[]>([LUIS, CARMEN]));
  reassign = vi.fn((id: string, memberId: string) =>
    of(
      conversation({
        id,
        status: 'ASSIGNED',
        assignedMemberId: memberId,
        assignedMemberName: 'Luis Soto',
      }),
    ),
  );
  conversations = vi.fn(() => of<ConversationView[]>([]));
}

class FakeRealtime {
  connect = vi.fn();
  disconnect = vi.fn();
  subscribe = vi.fn(() => () => undefined);
  onReconnect = vi.fn(() => () => undefined);
}

describe('ReassignDialog', () => {
  let api: FakePanelApi;

  beforeEach(() => {
    api = new FakePanelApi();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: PanelApi, useValue: api },
        { provide: RealtimeClient, useValue: new FakeRealtime() },
      ],
    });
    setRole('OWNER');
  });

  function setRole(role: Role): void {
    TestBed.inject(SessionState).setSession(panelSession('READY', { role }));
  }

  function render(mode: 'assign' | 'reassign' = 'reassign'): ComponentFixture<ReassignDialog> {
    const fixture = TestBed.createComponent(ReassignDialog);
    fixture.componentRef.setInput('conversationId', 'conv-2');
    fixture.componentRef.setInput('mode', mode);
    fixture.detectChanges();
    return fixture;
  }

  /** The dialog renders in the CDK overlay, outside the fixture. */
  function element(_fixture: ComponentFixture<ReassignDialog>): HTMLElement {
    return document.querySelector('.cdk-overlay-container') as HTMLElement;
  }

  function optionLabels(fixture: ComponentFixture<ReassignDialog>): string[] {
    return Array.from(
      element(fixture).querySelectorAll('.rl-pick-row'),
      (row) => `${row.querySelector('b')?.textContent} · ${row.querySelector('.rl-small')?.textContent}`,
    );
  }

  function choose(fixture: ComponentFixture<ReassignDialog>, memberId: string): void {
    const radio = element(fixture).querySelector<HTMLInputElement>(`input[value="${memberId}"]`);
    if (!radio) {
      throw new Error(`no option for ${memberId}`);
    }
    radio.checked = true;
    radio.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  function confirmButton(fixture: ComponentFixture<ReassignDialog>): HTMLButtonElement {
    const buttons = Array.from(element(fixture).querySelectorAll<HTMLButtonElement>('button'));
    const found = buttons.find((button) => button.classList.contains('rl-btn-primary'));
    if (!found) {
      throw new Error('no confirm button');
    }
    return found;
  }

  it('loads the people who may take the conversation and lists them with their role in Spanish', () => {
    const fixture = render();

    expect(api.assignees).toHaveBeenCalledWith('conv-2');
    expect(optionLabels(fixture)).toEqual(['Luis Soto · Ejecutivo', 'Carmen Ruiz · Administrador']);
    expect(element(fixture).querySelector('h2')?.textContent).toContain('Reasignar conversación');
  });

  it('titles the dialog for assigning a waiting conversation', () => {
    const fixture = render('assign');

    expect(element(fixture).querySelector('h2')?.textContent).toContain('Asignar conversación');
  });

  it('says so when nobody else can take the conversation, and keeps the confirm button off', () => {
    api.assignees.mockReturnValueOnce(of<Assignee[]>([]));

    const fixture = render();

    expect(element(fixture).textContent).toContain(
      'No hay nadie más que atienda esta área en este sitio.',
    );
    expect(element(fixture).querySelectorAll('input[type="radio"]')).toHaveLength(0);
    expect(confirmButton(fixture).disabled).toBe(true);
  });

  it('posts the chosen member and closes when the reassignment succeeds', () => {
    const fixture = render();
    const closed = vi.fn();
    fixture.componentInstance.closed.subscribe(closed);
    expect(confirmButton(fixture).disabled).toBe(true);

    choose(fixture, 'member-luis');
    expect(confirmButton(fixture).disabled).toBe(false);
    confirmButton(fixture).click();

    expect(api.reassign).toHaveBeenCalledWith('conv-2', 'member-luis');
    expect(closed).toHaveBeenCalledOnce();
  });

  it('keeps the dialog open with the server message for the member field', () => {
    api.reassign.mockReturnValueOnce(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 400,
            error: {
              title: 'Datos no válidos',
              errors: { memberId: 'Elige a alguien activo que atienda esta área en este sitio.' },
            },
          }),
      ),
    );
    const fixture = render();
    const closed = vi.fn();
    fixture.componentInstance.closed.subscribe(closed);
    choose(fixture, 'member-carmen');

    confirmButton(fixture).click();
    fixture.detectChanges();

    expect(closed).not.toHaveBeenCalled();
    expect(element(fixture).querySelector('rl-alert')?.textContent).toContain(
      'Elige a alguien activo que atienda esta área en este sitio.',
    );
  });

  it('shows the list error and retries the load', () => {
    api.assignees.mockReturnValueOnce(throwError(() => new Error('down')));
    const fixture = render();

    expect(element(fixture).querySelector('rl-alert')).not.toBeNull();

    const retry = Array.from(element(fixture).querySelectorAll('button')).find(
      (button) => button.textContent?.trim() === 'Reintentar',
    );
    retry?.click();
    fixture.detectChanges();

    expect(api.assignees).toHaveBeenCalledTimes(2);
    expect(optionLabels(fixture)).toHaveLength(2);
  });

  it('shows the loading state while the people are on their way', () => {
    const answer = new Subject<Assignee[]>();
    api.assignees.mockReturnValueOnce(answer);

    const fixture = render();
    expect(element(fixture).textContent).toContain('Cargando personas…');

    answer.next([LUIS]);
    answer.complete();
    fixture.detectChanges();
    expect(optionLabels(fixture)).toEqual(['Luis Soto · Ejecutivo']);
  });
});
