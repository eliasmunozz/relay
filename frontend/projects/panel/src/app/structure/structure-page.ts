import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NgTemplateOutlet } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { LucideChevronDown, LucideMessageSquare, LucidePlus } from '@lucide/angular';
import { Observable, finalize } from 'rxjs';
import {
  RL_MENU,
  RlAlert,
  RlBadge,
  RlButton,
  RlConfirmDialog,
  RlGrid,
  RlPage,
  RlPageNav,
  RlSection,
} from '@relay/shared';
import { PanelApi } from '../api/panel-api';
import { CompanyView, SiteInput, SiteView, StructureView, TeamView } from '../api/models';
import { problemOf, statusOf } from '../api/problem';
import { SettingsNav } from '../settings/settings-nav';
import { NameDialog } from './name-dialog';
import { SiteDialog } from './site-dialog';
import {
  channelStateLabel,
  channelStateTone,
  countLabel,
  singleCompanyOf,
} from './structure-rules';

/** What the name dialog asks for: a company or an area. */
interface NameRequest {
  readonly title: string;
  readonly label: string;
  readonly actionLabel: string;
  readonly initialName: string;
  readonly done: string;
  readonly save: (name: string) => Observable<unknown>;
}

interface SiteRequest {
  readonly site: SiteView | null;
  readonly done: string;
  readonly save: (input: SiteInput) => Observable<unknown>;
}

/** A destructive action waiting for its confirmation. */
interface ConfirmRequest {
  readonly title: string;
  readonly message: string;
  readonly confirmLabel: string;
  readonly done: string;
  readonly failure: string;
  readonly run: () => Observable<void>;
}

const LOAD_ERROR_MESSAGE = 'No pudimos cargar la estructura.';
const REFRESH_ERROR_MESSAGE = 'No pudimos actualizar la lista. Recarga la página.';
const CHANNEL_ERROR_MESSAGE = 'No pudimos crear el chat web. Inténtalo de nuevo.';
const DELETE_ERROR_MESSAGE = 'No pudimos eliminar. Inténtalo de nuevo.';

@Component({
  selector: 'rl-structure-page',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    RlAlert,
    RlBadge,
    RlButton,
    RlConfirmDialog,
    RlGrid,
    RlPage,
    RlPageNav,
    RlSection,
    RL_MENU,
    SettingsNav,
    LucideChevronDown,
    LucideMessageSquare,
    LucidePlus,
    NameDialog,
    SiteDialog,
  ],
  templateUrl: './structure-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StructurePage {
  private readonly api = inject(PanelApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly structure = signal<StructureView | null>(null);
  protected readonly companies = computed(() => this.structure()?.companies ?? []);
  /** With one company the page hides the company level. */
  protected readonly singleCompany = computed(() => singleCompanyOf(this.structure()));
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly nameRequest = signal<NameRequest | null>(null);
  protected readonly siteRequest = signal<SiteRequest | null>(null);
  protected readonly confirmRequest = signal<ConfirmRequest | null>(null);
  protected readonly confirmBusy = signal(false);
  /** Site whose web chat is being created. */
  protected readonly channelBusySiteId = signal<string | null>(null);

  protected readonly channelStateLabel = channelStateLabel;
  protected readonly channelStateTone = channelStateTone;
  protected readonly countLabel = countLabel;
  protected readonly loadError = LOAD_ERROR_MESSAGE;

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.api
      .structure()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (structure) => {
          this.structure.set(structure);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  /** Reloads the list after a change, without the loading state. */
  private refresh(): void {
    this.api
      .structure()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (structure) => this.structure.set(structure),
        error: () => this.actionError.set(REFRESH_ERROR_MESSAGE),
      });
  }

  // Companies

  protected addCompany(): void {
    this.clearMessages();
    this.nameRequest.set({
      title: 'Agregar empresa',
      label: 'Nombre de la empresa',
      actionLabel: 'Agregar',
      initialName: '',
      done: 'Agregamos la empresa.',
      save: (name) => this.api.createCompany({ name }),
    });
  }

  protected renameCompany(company: CompanyView): void {
    this.clearMessages();
    this.nameRequest.set({
      title: 'Renombrar empresa',
      label: 'Nombre de la empresa',
      actionLabel: 'Guardar',
      initialName: company.name,
      done: 'Guardamos el nombre de la empresa.',
      save: (name) => this.api.renameCompany(company.id, { name }),
    });
  }

  protected askDeleteCompany(company: CompanyView): void {
    this.clearMessages();
    this.confirmRequest.set({
      title: `¿Eliminar ${company.name}?`,
      message:
        'Solo puedes eliminar una empresa cuando ya no tiene sitios ni áreas. Primero elimina esos sitios y áreas.',
      confirmLabel: 'Eliminar',
      done: 'Eliminamos la empresa.',
      failure: DELETE_ERROR_MESSAGE,
      run: () => this.api.deleteCompany(company.id),
    });
  }

  // Sites

  protected addSite(company: CompanyView): void {
    this.clearMessages();
    this.siteRequest.set({
      site: null,
      done: 'Agregamos el sitio.',
      save: (input) => this.api.createSite(company.id, input),
    });
  }

  protected editSite(site: SiteView): void {
    this.clearMessages();
    this.siteRequest.set({
      site,
      done: 'Guardamos el sitio.',
      save: (input) => this.api.updateSite(site.id, input),
    });
  }

  protected askDeleteSite(site: SiteView): void {
    this.clearMessages();
    const chatNote = site.channel
      ? ' Su chat web también se eliminará y dejará de funcionar en la tienda.'
      : '';
    this.confirmRequest.set({
      title: `¿Eliminar ${site.name}?`,
      message: `Se eliminará ${site.name}.${chatNote}`,
      confirmLabel: 'Eliminar',
      done: 'Eliminamos el sitio.',
      failure: DELETE_ERROR_MESSAGE,
      run: () => this.api.deleteSite(site.id),
    });
  }

  protected createChannel(site: SiteView): void {
    if (this.channelBusySiteId() !== null) {
      return;
    }

    this.clearMessages();
    this.channelBusySiteId.set(site.id);
    this.api
      .createChannel(site.id)
      .pipe(
        finalize(() => this.channelBusySiteId.set(null)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (channel) => {
          void this.router.navigate(['/ajustes', 'canales', channel.id]);
        },
        error: (error: unknown) => {
          const conflict = statusOf(error) === 409;
          this.actionError.set(
            conflict ? (problemOf(error).detail ?? CHANNEL_ERROR_MESSAGE) : CHANNEL_ERROR_MESSAGE,
          );
          if (conflict) {
            this.refresh();
          }
        },
      });
  }

  // Areas

  protected addTeam(company: CompanyView): void {
    this.clearMessages();
    this.nameRequest.set({
      title: 'Agregar área',
      label: 'Nombre del área',
      actionLabel: 'Agregar',
      initialName: '',
      done: 'Agregamos el área.',
      save: (name) => this.api.createTeam(company.id, { name }),
    });
  }

  protected renameTeam(team: TeamView): void {
    this.clearMessages();
    this.nameRequest.set({
      title: 'Renombrar área',
      label: 'Nombre del área',
      actionLabel: 'Guardar',
      initialName: team.name,
      done: 'Guardamos el nombre del área.',
      save: (name) => this.api.renameTeam(team.id, { name }),
    });
  }

  protected askDeleteTeam(team: TeamView): void {
    this.clearMessages();
    this.confirmRequest.set({
      title: `¿Eliminar el área ${team.name}?`,
      message: 'Los ejecutivos con acceso a esta área lo pierden.',
      confirmLabel: 'Eliminar',
      done: 'Eliminamos el área.',
      failure: DELETE_ERROR_MESSAGE,
      run: () => this.api.deleteTeam(team.id),
    });
  }

  // Dialogs and confirmations

  protected onNameSaved(request: NameRequest): void {
    this.nameRequest.set(null);
    this.notice.set(request.done);
    this.refresh();
  }

  protected onSiteSaved(request: SiteRequest): void {
    this.siteRequest.set(null);
    this.notice.set(request.done);
    this.refresh();
  }

  protected confirmAction(): void {
    const request = this.confirmRequest();
    if (request === null || this.confirmBusy()) {
      return;
    }

    this.confirmBusy.set(true);
    request
      .run()
      .pipe(
        finalize(() => this.confirmBusy.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.confirmRequest.set(null);
          this.notice.set(request.done);
          this.refresh();
        },
        error: (error: unknown) => {
          this.confirmRequest.set(null);
          this.actionError.set(
            statusOf(error) === 409
              ? (problemOf(error).detail ?? request.failure)
              : request.failure,
          );
        },
      });
  }

  private clearMessages(): void {
    this.notice.set(null);
    this.actionError.set(null);
  }
}
