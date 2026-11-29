import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RlBadge, RlPage } from '@relay/shared';
import { map } from 'rxjs';
import { RealtimeClient } from '../api/realtime';
import { AreaFilter } from './area-filter';
import { ContactPanel } from './contact-panel';
import { ConversationList } from './conversation-list';
import { ConversationView } from './conversation-view';
import { InboxStore } from './inbox.store';
import { SiteFilter } from './site-filter';

/** Up to this width the inbox shows one pane at a time: the queue, or the open conversation. */
export const ONE_PANE_QUERY = '(max-width: 900px)';

/**
 * The inbox opens the socket and subscribes while it is shown, and drops both when the member
 * leaves it. Only the inbox listens in real time, so the shell does not keep a socket open.
 */
@Component({
  selector: 'rl-inbox-page',
  imports: [RlPage, RlBadge, SiteFilter, AreaFilter, ConversationList, ConversationView, ContactPanel],
  template: `
    <rl-page title="Bandeja" flush [bar]="!(onePane() && hasSelection())">
      <ng-container rlPageMeta>
        @if (realtime.connected()) {
          <rl-badge tone="success" role="status">En vivo</rl-badge>
        } @else {
          <rl-badge tone="danger" role="status">Sin conexión en vivo</rl-badge>
        }
        <span class="rl-hint rl-hide-phone"
          ><b>{{ store.waitingTotal() }}</b> sin tomar en {{ store.organizationName() }}</span
        >
      </ng-container>
      <ng-container rlPageActions>
        <rl-site-filter />
        <rl-area-filter />
      </ng-container>
      <div class="workspace" [class.show-thread]="hasSelection()">
        <rl-conversation-list />
        <rl-conversation-view />
        <rl-contact-panel />
      </div>
    </rl-page>
  `,
  styleUrl: './inbox-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InboxPage {
  protected readonly store = inject(InboxStore);
  protected readonly realtime = inject(RealtimeClient);
  protected readonly hasSelection = computed(() => this.store.selectedConversationId() !== null);
  /** On one pane, the open conversation takes the whole screen: the action bar steps aside. */
  protected readonly onePane = toSignal(
    inject(BreakpointObserver)
      .observe(ONE_PANE_QUERY)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  constructor() {
    this.store.start();
    inject(DestroyRef).onDestroy(() => this.store.stop());
  }
}
