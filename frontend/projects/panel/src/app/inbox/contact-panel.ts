import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RlAvatar } from '@relay/shared';
import { initialsOf } from '../ui/initials';
import { contactNameOf, statusLabel } from './inbox-rules';
import { InboxStore } from './inbox.store';

/** What the panel knows about the open conversation's contact, on wide screens next to it. */
@Component({
  selector: 'rl-contact-panel',
  imports: [DatePipe, RlAvatar],
  template: `
    @if (store.openConversation(); as conversation) {
      <div class="head">
        <rl-avatar [initials]="initials()" tone="peach" size="lg" />
        <div>
          <b>{{ name() }}</b>
          <span>{{ statusText() }}</span>
        </div>
      </div>
      <section class="block" aria-labelledby="contact-data">
        <h3 id="contact-data">Contacto</h3>
        <dl>
          <dt>Nombre</dt>
          <dd>{{ conversation.contact.name || 'Sin nombre' }}</dd>
          <dt>Correo</dt>
          <dd>{{ conversation.contact.email || 'No lo dejó' }}</dd>
          @if (conversation.contact.rut) {
            <dt>RUT</dt>
            <dd>{{ conversation.contact.rut }}</dd>
          }
        </dl>
      </section>
      <section class="block" aria-labelledby="contact-conversation">
        <h3 id="contact-conversation">Esta conversación</h3>
        <dl>
          <dt>Sitio</dt>
          <dd>{{ store.sitesById()[conversation.siteId]?.name }}</dd>
          <dt>Área</dt>
          <dd>{{ store.teamsById()[conversation.teamId]?.name }}</dd>
          <dt>Inicio</dt>
          <dd>{{ conversation.createdAt | date: 'd MMM, HH:mm' }}</dd>
          <dt>Atiende</dt>
          <dd>{{ conversation.assignedMemberName || 'Nadie aún' }}</dd>
        </dl>
      </section>
    }
  `,
  styleUrl: './contact-panel.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'complementary', 'aria-label': 'Datos del contacto' },
})
export class ContactPanel {
  protected readonly store = inject(InboxStore);
  protected readonly name = computed(() => {
    const conversation = this.store.openConversation();
    return conversation ? contactNameOf(conversation) : '';
  });
  protected readonly initials = computed(() => initialsOf(this.name()));
  protected readonly statusText = computed(() => {
    const conversation = this.store.openConversation();
    return conversation ? statusLabel(conversation, this.store.memberId()) : '';
  });
}
