import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideArrowRight } from '@lucide/angular';
import { RlButton, RlPage } from '@relay/shared';
import { OrganizationSummary } from '../api/models';
import { OrganizationForm } from './organization-form';

/** Creates an organization with its owner; the form shows what the server answered until dismissed. */
@Component({
  selector: 'rl-new-organization-page',
  imports: [RouterLink, RlButton, RlPage, OrganizationForm, LucideArrowRight],
  template: `
    <rl-page title="Nueva organización" backLink="/organizaciones" backLabel="Clientes">
      <span rlPageMeta>Crea la organización y la primera persona con acceso, su propietario.</span>
      @if (created(); as organization) {
        <a rlPageActions rlButton="primary" [routerLink]="['/organizaciones', organization.id]">
          <span class="rl-btn-label">Ver {{ organization.name }}</span>
          <svg lucideArrowRight aria-hidden="true"></svg>
        </a>
      }
      <div class="body">
        <rl-organization-form (created)="created.set($event)" />
      </div>
    </rl-page>
  `,
  styles: '.body { max-width: 880px; }',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NewOrganizationPage {
  protected readonly created = signal<OrganizationSummary | null>(null);
}
