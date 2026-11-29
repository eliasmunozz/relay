import { ChangeDetectionStrategy, Component, booleanAttribute, input } from '@angular/core';

interface QueueSample {
  readonly initials: string;
  readonly name: string;
  readonly text: string;
  readonly urgency: 'ok' | 'warn' | 'late';
  readonly wait: string;
  readonly area: string;
}

// Decorative sample on the brand side; fictitious people
const QUEUE: readonly QueueSample[] = [
  { initials: 'VS', name: 'Valentina Soto', text: '¿El sofá viene con patas?', urgency: 'ok', wait: '2 min', area: 'Ventas' },
  { initials: 'MP', name: 'Martín Pérez', text: 'Mi pedido dice entregado…', urgency: 'warn', wait: '9 min', area: 'Postventa' },
  { initials: 'AR', name: 'Antonia Ríos', text: '¿Tienen la lámpara en stock?', urgency: 'late', wait: '16 min', area: 'Ventas' },
];

/**
 * Pages without a session: the brand and a sample queue on the left, the form card on the right; on narrow screens,
 * only the card. The page projects its title (`.rl-auth-title`), lead, form (`.rl-auth-form`) and foot.
 */
@Component({
  selector: 'rl-auth-layout',
  template: `
    <aside class="rl-auth-brand" aria-hidden="true">
      <div class="rl-auth-logo">
        <span class="rl-logo-mark">R</span>
        <span class="rl-auth-word">Relay@if (platform()) {<small>Plataforma</small>}</span>
      </div>
      <div class="rl-auth-pitch">
        @if (platform()) {
          <p class="rl-auth-kicker">Administración de Relay</p>
          <h2>Organizaciones y accesos de la plataforma, en un solo lugar.</h2>
        } @else {
          <p class="rl-auth-kicker">Atención al cliente para tiendas en línea</p>
          <h2>Cada conversación, en la cola correcta y a tiempo.</h2>
          <div class="rl-auth-art">
            @for (row of queue; track row.name) {
              <div class="rl-auth-art-row" [attr.data-urgency]="row.urgency">
                <span class="rl-auth-art-initials">{{ row.initials }}</span>
                <span class="rl-grow"><b>{{ row.name }}</b><span>{{ row.text }}</span></span>
                <span class="rl-auth-art-wait">{{ row.wait }}</span>
                <span class="rl-auth-art-tag">{{ row.area }}</span>
              </div>
            }
          </div>
        }
      </div>
      <p class="rl-auth-legal">© {{ year }} Relay</p>
    </aside>
    <main class="rl-auth-main">
      <div class="rl-auth-card" [class.is-wide]="wide()">
        <div class="rl-auth-mobile-logo" aria-hidden="true">
          <span class="rl-logo-mark">R</span>
          <span class="rl-auth-word">Relay@if (platform()) {<small>Plataforma</small>}</span>
        </div>
        <ng-content />
      </div>
    </main>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RlAuthLayout {
  readonly platform = input(false, { transform: booleanAttribute });
  readonly wide = input(false, { transform: booleanAttribute });
  protected readonly queue = QUEUE;
  protected readonly year = new Date().getFullYear();
}
