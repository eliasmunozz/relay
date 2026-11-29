import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LucideBot, LucideChartColumn, LucideContact, LucideSettings } from '@lucide/angular';
import { LucideIconInput } from '@lucide/angular';
import { RlBadge, RlEmptyState, RlPage } from '@relay/shared';

/** What each section that is not built yet will hold, so the page is not a dead end. */
const DESCRIPTIONS: Record<string, string> = {
  Contactos:
    'Aquí verás a las personas que le han escrito a tu tienda, con su historial de conversaciones.',
  Reportes: 'Tiempos de respuesta y conversaciones por área, por sitio y por ejecutivo.',
  Bot: 'Flujos automáticos que responden las preguntas frecuentes antes de pasar a un ejecutivo.',
  Ajustes: 'Tu organización todavía no tiene ajustes que puedas cambiar.',
};

const ICONS: Record<string, LucideIconInput> = {
  Contactos: LucideContact,
  Reportes: LucideChartColumn,
  Bot: LucideBot,
};

@Component({
  selector: 'rl-section-placeholder',
  imports: [RlPage, RlEmptyState, RlBadge],
  template: `
    <rl-page [title]="title()">
      <span rlPageMeta>Disponible en una próxima versión</span>
      <rl-empty-state [title]="title()" [text]="description()" [icon]="icon()">
        <rl-badge tone="info" plain>Próximamente</rl-badge>
      </rl-empty-state>
    </rl-page>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SectionPlaceholder {
  readonly title = input.required<string>();

  protected readonly description = computed(() => DESCRIPTIONS[this.title()] ?? '');
  protected readonly icon = computed(() => ICONS[this.title()] ?? LucideSettings);
}
