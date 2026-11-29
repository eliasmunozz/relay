import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import {
  LucideArrowDown,
  LucideArrowUp,
  LucideCopy,
  LucideRefreshCw,
  LucideSave,
  LucideTrash2,
} from '@lucide/angular';
import {
  RlAlert,
  RlBadge,
  RlButton,
  RlConfirmDialog,
  RlControl,
  RlField,
  RlFold,
  RlPage,
  RlPageNav,
  RlSection,
  RlSwitch,
} from '@relay/shared';
import { forkJoin, finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import {
  ChannelView,
  CompanyView,
  FieldMode,
  SiteView,
  StructureView,
  TeamView,
} from '../api/models';
import { fieldErrorsOf, statusOf } from '../api/problem';
import { SettingsNav } from '../settings/settings-nav';
import { failureMessage } from '../ui/messages';
import { NAME_MAX_LENGTH } from '../structure/name-dialog';
import {
  AreaRow,
  FIELD_MODES,
  FIELD_MODE_LABELS,
  WELCOME_MAX_LENGTH,
  areaRows,
  buildChannelUpdate,
  moveTeam,
  toggleTeam,
} from './channel-form';

/** Fields with a client message; the field modes and the areas show server errors only. */
type TextField = 'name' | 'welcomeMessage' | 'allowedOrigins';
type ChannelField = TextField | 'nameField' | 'emailField' | 'rutField' | 'teamIds';
type ConfirmAction = 'rotate' | 'delete';

export const INSTALL_HINT = 'Pégalo antes de </body> en tu tienda. En Shopify, en theme.liquid.';
const LOAD_ERROR_MESSAGE = 'No pudimos cargar el chat web.';
const NOT_FOUND_MESSAGE = 'No encontramos este chat web.';
const SAVE_ERROR_MESSAGE = 'No pudimos guardar los cambios. Inténtalo de nuevo.';
const ROTATE_ERROR_MESSAGE = 'No pudimos cambiar la clave. Inténtalo de nuevo.';
const DELETE_ERROR_MESSAGE = 'No pudimos eliminar el chat web. Inténtalo de nuevo.';
const SAVED_MESSAGE = 'Guardamos los cambios.';
const ROTATED_MESSAGE = 'Creamos una clave nueva. Pega el código nuevo en tu tienda.';
const COPIED_MESSAGE = 'Código copiado.';
const MANUAL_COPY_MESSAGE = 'Selecciona el código y cópialo.';

@Component({
  selector: 'rl-channel-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    RlAlert,
    RlBadge,
    RlButton,
    RlConfirmDialog,
    RlControl,
    RlField,
    RlFold,
    RlPage,
    RlPageNav,
    RlSection,
    RlSwitch,
    SettingsNav,
    LucideArrowDown,
    LucideArrowUp,
    LucideCopy,
    LucideRefreshCw,
    LucideSave,
    LucideTrash2,
  ],
  templateUrl: './channel-page.html',
  styleUrl: './channel-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChannelPage implements OnInit {
  /** Route parameter: the channel id. */
  readonly id = input.required<string>();

  private readonly api = inject(PanelApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly fieldModes = FIELD_MODES;
  protected readonly fieldModeLabels = FIELD_MODE_LABELS;
  protected readonly installHint = INSTALL_HINT;
  protected readonly welcomeMaxLength = WELCOME_MAX_LENGTH;
  protected readonly loadError = LOAD_ERROR_MESSAGE;
  protected readonly notFoundMessage = NOT_FOUND_MESSAGE;

  protected readonly channel = signal<ChannelView | null>(null);
  private readonly structure = signal<StructureView | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);
  protected readonly notFound = signal(false);

  /** The company that owns the channel's site, from the structure. */
  private readonly company = computed<CompanyView | null>(() => {
    const channel = this.channel();
    const structure = this.structure();
    if (!channel || !structure) {
      return null;
    }
    return structure.companies.find((company) => company.id === channel.companyId) ?? null;
  });
  protected readonly siteName = computed<string>(() => {
    const channel = this.channel();
    const sites: readonly SiteView[] = (this.structure()?.companies ?? []).flatMap(
      (company) => company.sites,
    );
    return sites.find((site) => site.id === channel?.siteId)?.name ?? '';
  });
  /** The title names the site when it is known. */
  protected readonly pageTitle = computed<string>(() => {
    const name = this.siteName();
    return name ? `Chat web · ${name}` : 'Chat web';
  });
  private readonly teams = computed<readonly TeamView[]>(() => this.company()?.teams ?? []);
  protected readonly areas = computed<AreaRow[]>(() => areaRows(this.teams(), this.teamIds()));

  /** Offered areas in offer order. */
  protected readonly teamIds = signal<readonly string[]>([]);

  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(NAME_MAX_LENGTH),
      ],
    }),
    welcomeMessage: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(WELCOME_MAX_LENGTH),
      ],
    }),
    nameField: new FormControl<FieldMode>('OPTIONAL', { nonNullable: true }),
    emailField: new FormControl<FieldMode>('REQUIRED', { nonNullable: true }),
    rutField: new FormControl<FieldMode>('OPTIONAL', { nonNullable: true }),
    allowedOrigins: new FormControl('', { nonNullable: true }),
    enabled: new FormControl(true, { nonNullable: true }),
  });

  protected readonly saving = signal(false);
  protected readonly serverErrors = signal<Partial<Record<ChannelField, string>>>({});
  protected readonly formError = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly copyMessage = signal<string | null>(null);
  protected readonly confirmAction = signal<ConfirmAction | null>(null);
  protected readonly confirmBusy = signal(false);

  constructor() {
    // Any edit clears the server errors: they describe the values that were sent.
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.serverErrors.set({});
    });
  }

  ngOnInit(): void {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.notFound.set(false);
    forkJoin({ channel: this.api.channel(this.id()), structure: this.api.structure() })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ channel, structure }) => {
          this.structure.set(structure);
          this.apply(channel);
          this.loading.set(false);
        },
        error: (error: unknown) => {
          this.loading.set(false);
          if (statusOf(error) === 404) {
            this.notFound.set(true);
          } else {
            this.loadFailed.set(true);
          }
        },
      });
  }

  protected fieldError(field: TextField): string | null {
    const serverError = this.serverErrors()[field];
    if (serverError) {
      return serverError;
    }
    const control = this.form.controls[field];
    if (!control.touched || control.valid) {
      return null;
    }
    return clientMessage(field, control.errors ?? {});
  }

  protected modesError(): string | null {
    const errors = this.serverErrors();
    return errors.nameField ?? errors.emailField ?? errors.rutField ?? null;
  }

  protected welcomeLength(): number {
    return this.form.controls.welcomeMessage.value.length;
  }

  protected toggleArea(teamId: string, event: Event): void {
    const checked = (event.target as HTMLInputElement).checked;
    this.serverErrors.set({});
    this.teamIds.update((ids) => toggleTeam(ids, teamId, checked));
  }

  protected moveArea(teamId: string, step: -1 | 1): void {
    this.serverErrors.set({});
    this.teamIds.update((ids) => moveTeam(ids, teamId, step));
  }

  protected save(): void {
    this.form.markAllAsTouched();
    const channel = this.channel();
    if (this.form.invalid || this.saving() || channel === null) {
      return;
    }

    this.clearMessages();
    this.saving.set(true);
    const update = buildChannelUpdate({ ...this.form.getRawValue(), teamIds: this.teamIds() });
    this.api
      .updateChannel(channel.id, update)
      .pipe(
        finalize(() => this.saving.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (updated) => {
          this.apply(updated);
          this.notice.set(SAVED_MESSAGE);
        },
        error: (error: unknown) => this.showSaveError(error),
      });
  }

  protected copySnippet(block: HTMLElement): void {
    selectText(block);
    const clipboard = navigator.clipboard;
    if (!clipboard) {
      this.copyMessage.set(MANUAL_COPY_MESSAGE);
      return;
    }
    clipboard.writeText(block.textContent ?? '').then(
      () => this.copyMessage.set(COPIED_MESSAGE),
      () => this.copyMessage.set(MANUAL_COPY_MESSAGE),
    );
  }

  protected runConfirmed(): void {
    const action = this.confirmAction();
    const channel = this.channel();
    if (action === null || channel === null || this.confirmBusy()) {
      return;
    }

    this.clearMessages();
    this.confirmBusy.set(true);
    if (action === 'rotate') {
      this.api
        .rotateChannelKey(channel.id)
        .pipe(
          finalize(() => this.confirmBusy.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (rotated) => {
            // The form may hold unsaved edits: only the installation code changes.
            this.channel.set(rotated);
            this.confirmAction.set(null);
            this.notice.set(ROTATED_MESSAGE);
          },
          error: () => {
            this.confirmAction.set(null);
            this.actionError.set(ROTATE_ERROR_MESSAGE);
          },
        });
      return;
    }

    this.api
      .deleteChannel(channel.id)
      .pipe(
        finalize(() => this.confirmBusy.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.confirmAction.set(null);
          void this.router.navigateByUrl('/ajustes/estructura');
        },
        error: () => {
          this.confirmAction.set(null);
          this.actionError.set(DELETE_ERROR_MESSAGE);
        },
      });
  }

  /** Fills the form and the offer from the server state. */
  private apply(channel: ChannelView): void {
    this.channel.set(channel);
    this.form.reset({
      name: channel.name,
      welcomeMessage: channel.welcomeMessage,
      nameField: channel.nameField,
      emailField: channel.emailField,
      rutField: channel.rutField,
      allowedOrigins: channel.allowedOrigins.join('\n'),
      enabled: channel.enabled,
    });
    const known = new Set(this.teams().map((team) => team.id));
    this.teamIds.set(channel.teamIds.filter((id) => known.has(id)));
  }

  private showSaveError(error: unknown): void {
    if (statusOf(error) === 400) {
      const errors = fieldErrorsOf(error, [
        'name',
        'welcomeMessage',
        'nameField',
        'emailField',
        'rutField',
        'allowedOrigins',
        'teamIds',
      ]);
      if (Object.keys(errors).length > 0) {
        this.serverErrors.set(errors);
        return;
      }
    }
    this.formError.set(failureMessage(error, SAVE_ERROR_MESSAGE));
  }

  private clearMessages(): void {
    this.notice.set(null);
    this.actionError.set(null);
    this.formError.set(null);
    this.copyMessage.set(null);
  }
}

/** Selects the text of a block, so the reader can copy it by hand. */
function selectText(node: HTMLElement): void {
  const selection = window.getSelection();
  if (!selection) {
    return;
  }
  const range = document.createRange();
  range.selectNodeContents(node);
  selection.removeAllRanges();
  selection.addRange(range);
}

function clientMessage(field: TextField, errors: Record<string, unknown>): string | null {
  switch (field) {
    case 'name':
      return errors['maxlength']
        ? `Usa como máximo ${NAME_MAX_LENGTH} caracteres.`
        : 'Escribe el nombre.';
    case 'welcomeMessage':
      return errors['maxlength']
        ? `Usa como máximo ${WELCOME_MAX_LENGTH} caracteres.`
        : 'Escribe el mensaje de bienvenida.';
    case 'allowedOrigins':
      return null;
  }
}
