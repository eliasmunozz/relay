import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RlSideNav, RlSideNavLink } from '@relay/shared';

/**
 * The settings sections, next to each settings page's content. Each page projects it into its `rl-page` as
 * `<rl-settings-nav rlPageNav />`.
 */
@Component({
  selector: 'rl-settings-nav',
  imports: [RlSideNav],
  template: `<rl-side-nav title="Ajustes" [links]="links" />`,
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
})
export class SettingsNav {
  protected readonly links: readonly RlSideNavLink[] = [
    { label: 'Equipo', link: '/ajustes/equipo' },
    // A channel's page belongs to the structure, where its site lives
    { label: 'Sitios y áreas', link: '/ajustes/estructura', also: ['/ajustes/canales'] },
    { label: 'Horarios y feriados', link: '/ajustes/horarios' },
    { label: 'Asistente IA', link: '/ajustes/asistente' },
    { label: 'Categorías de análisis', link: '/ajustes/categorias' },
  ];
}
