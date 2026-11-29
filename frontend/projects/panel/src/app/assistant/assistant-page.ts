import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  RlAlert,
  RlButton,
  RlControl,
  RlEmptyState,
  RlField,
  RlPage,
  RlPageNav,
  RlSection,
  RlSwitch,
  RlTag,
} from '@relay/shared';
import { Subscription, finalize, forkJoin } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import {
  AssistantMode,
  AssistantSettings,
  AssistantTestReply,
  ChannelView,
  CompanyView,
  StructureView,
  TeamView,
} from '../api/models';
import { fieldErrorsOf, problemOf, statusOf } from '../api/problem';
import { toggleTeam } from '../channel/channel-form';
import { SettingsNav } from '../settings/settings-nav';
import { failureMessage } from '../ui/messages';
import {
  ASSISTANT_MODES,
  ASSISTANT_MODE_LABELS,
  ASSISTANT_NAME_MAX_LENGTH,
  AI_REASON_LABELS,
  ClientField,
  INSTRUCTIONS_MAX_LENGTH,
  KNOWLEDGE_MAX_LENGTH,
  MAX_REPLIES_MAX,
  MAX_REPLIES_MIN,
  TEST_TEXT_MAX_LENGTH,
  TestTurn,
  buildAssistantInput,
  clientMessage,
  handoffLine,
  testMessagesOf,
} from './assistant-rules';

/** Every field the server can reject. */
type AssistantField = ClientField | 'enabled' | 'mode' | 'teamIds';

/** A site with a web chat, the one the assistant answers in. */
interface SiteOption {
  readonly id: string;
  readonly channelId: string;
  readonly label: string;
  readonly company: CompanyView;
}

const ASSISTANT_NAME_DEFAULT = 'relAI';
const AI_UNAVAILABLE_TEXT = 'La IA no está disponible en este momento.';
const LOAD_ERROR_MESSAGE = 'No pudimos cargar el asistente.';
const SAVE_ERROR_MESSAGE = 'No pudimos guardar los cambios. Inténtalo de nuevo.';
const TEST_ERROR_MESSAGE = 'No pudimos probar el asistente. Inténtalo de nuevo.';
const SAVED_MESSAGE = 'Cambios guardados.';

/** The assistant of each site with a web chat: its settings, and a test with the unsaved form. OWNER and ADMIN. */
@Component({
  selector: 'rl-assistant-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    RlAlert,
    RlButton,
    RlControl,
    RlEmptyState,
    RlField,
    RlPage,
    RlPageNav,
    RlSection,
    RlSwitch,
    RlTag,
    SettingsNav,
  ],
  templateUrl: './assistant-page.html',
  styleUrl: './assistant-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AssistantPage {
  private readonly api = inject(PanelApi);
  private readonly destroyRef = inject(DestroyRef);
  private siteRequest: Subscription | null = null;

  protected readonly modes = ASSISTANT_MODES;
  protected readonly modeLabels = ASSISTANT_MODE_LABELS;
  protected readonly instructionsMaxLength = INSTRUCTIONS_MAX_LENGTH;
  protected readonly knowledgeMaxLength = KNOWLEDGE_MAX_LENGTH;
  protected readonly testTextMaxLength = TEST_TEXT_MAX_LENGTH;
  protected readonly loadError = LOAD_ERROR_MESSAGE;

  private readonly structure = signal<StructureView | null>(null);
  private readonly pickedSiteId = signal<string | null>(null);
  /** Only the sites with a web chat: the assistant answers in the chat. */
  protected readonly sites = computed<readonly SiteOption[]>(() => {
    const companies = this.structure()?.companies ?? [];
    const several = companies.length > 1;
    return companies.flatMap((company) =>
      company.sites.flatMap((site) =>
        site.channel === null
          ? []
          : [
              {
                id: site.id,
                channelId: site.channel.id,
                label: several ? `${company.name} · ${site.name}` : site.name,
                company,
              },
            ],
      ),
    );
  });
  /** The site the page shows: the one picked, otherwise the first one with a web chat. */
  protected readonly selected = computed<SiteOption | null>(
    () => this.sites().find((site) => site.id === this.pickedSiteId()) ?? this.sites()[0] ?? null,
  );

  protected readonly channel = signal<ChannelView | null>(null);
  protected readonly settings = signal<AssistantSettings | null>(null);
  protected readonly loading = signal(true);
  protected readonly loadFailed = signal(false);

  /** The areas the site's web chat offers, in the order the visitor sees them. */
  protected readonly areas = computed<readonly TeamView[]>(() => {
    const channel = this.channel();
    const selected = this.selected();
    if (!channel || !selected) {
      return [];
    }
    const teams = new Map(selected.company.teams.map((team) => [team.id, team]));
    return channel.teamIds.flatMap((id) => {
      const team = teams.get(id);
      return team ? [team] : [];
    });
  });

  protected readonly aiReasonText = computed(() => {
    const reason = this.settings()?.aiReason;
    return reason ? AI_REASON_LABELS[reason] : AI_UNAVAILABLE_TEXT;
  });

  protected readonly form = new FormGroup({
    enabled: new FormControl(false, { nonNullable: true }),
    name: new FormControl(ASSISTANT_NAME_DEFAULT, {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.pattern(/\S/),
        Validators.maxLength(ASSISTANT_NAME_MAX_LENGTH),
      ],
    }),
    mode: new FormControl<AssistantMode>('NO_AGENTS', { nonNullable: true }),
    teamIds: new FormControl<readonly string[]>([], { nonNullable: true }),
    instructions: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(INSTRUCTIONS_MAX_LENGTH)],
    }),
    knowledge: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(KNOWLEDGE_MAX_LENGTH)],
    }),
    maxReplies: new FormControl(8, {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.min(MAX_REPLIES_MIN),
        Validators.max(MAX_REPLIES_MAX),
      ],
    }),
  });

  protected readonly saving = signal(false);
  protected readonly serverErrors = signal<Partial<Record<AssistantField, string>>>({});
  protected readonly notice = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);

  /** The test: the transcript so far, and the visitor's next text. */
  protected readonly turns = signal<readonly TestTurn[]>([]);
  protected readonly handedOff = computed(() =>
    this.turns().some((turn) => turn.kind === 'handoff'),
  );
  protected readonly visitorText = new FormControl('', {
    nonNullable: true,
    validators: [Validators.pattern(/\S/), Validators.maxLength(TEST_TEXT_MAX_LENGTH)],
  });
  protected readonly testing = signal(false);
  protected readonly testError = signal<string | null>(null);

  constructor() {
    // Any edit clears the server errors: they describe the values that were sent.
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.serverErrors.set({});
    });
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
          this.loadSite();
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  protected selectSite(siteId: string): void {
    if (siteId === this.selected()?.id) {
      return;
    }
    this.pickedSiteId.set(siteId);
    this.clearMessages();
    this.resetTest();
    this.loadSite();
  }

  protected fieldError(field: ClientField): string | null {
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

  protected instructionsLength(): number {
    return this.form.controls.instructions.value.length;
  }

  protected knowledgeLength(): number {
    return this.form.controls.knowledge.value.length;
  }

  protected isAreaChecked(teamId: string): boolean {
    return this.form.controls.teamIds.value.includes(teamId);
  }

  protected toggleArea(teamId: string, event: Event): void {
    const checked = (event.target as HTMLInputElement).checked;
    const control = this.form.controls.teamIds;
    control.setValue(toggleTeam(control.value, teamId, checked));
  }

  protected save(): void {
    this.form.markAllAsTouched();
    const selected = this.selected();
    if (this.form.invalid || this.saving() || selected === null || this.settings() === null) {
      return;
    }

    this.clearMessages();
    this.saving.set(true);
    this.api
      .updateAssistant(selected.id, buildAssistantInput(this.form.getRawValue()))
      .pipe(
        finalize(() => this.saving.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (saved) => {
          this.apply(saved);
          this.notice.set(SAVED_MESSAGE);
        },
        error: (error: unknown) => this.showSaveError(error),
      });
  }

  /** Sends the visitor's text with the unsaved form; the reply joins the transcript. */
  protected sendTest(): void {
    const site = this.selected();
    const text = this.visitorText.value.trim();
    if (
      site === null ||
      text === '' ||
      this.visitorText.invalid ||
      this.testing() ||
      this.handedOff()
    ) {
      return;
    }

    const { name, instructions, knowledge } = buildAssistantInput(this.form.getRawValue());
    const messages = testMessagesOf(this.turns(), text);
    this.testing.set(true);
    this.testError.set(null);
    this.api
      .testAssistant(site.id, { name, instructions, knowledge, messages })
      .pipe(
        finalize(() => this.testing.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (reply) => {
          // The owner may have changed the site meanwhile: its test is not this one's
          if (this.selected()?.id === site.id) {
            this.addTurns(text, name || ASSISTANT_NAME_DEFAULT, reply);
          }
        },
        error: (error: unknown) => {
          this.testError.set(problemOf(error).detail || TEST_ERROR_MESSAGE);
        },
      });
  }

  protected restartTest(): void {
    this.resetTest();
  }

  /** Fetches the assistant of the site on show and the areas of its web chat; a newer choice replaces an older one. */
  private loadSite(): void {
    const site = this.selected();
    this.siteRequest?.unsubscribe();
    this.settings.set(null);
    this.channel.set(null);
    if (site === null) {
      this.loading.set(false);
      return;
    }

    this.loading.set(true);
    this.loadFailed.set(false);
    this.siteRequest = forkJoin({
      settings: this.api.assistant(site.id),
      channel: this.api.channel(site.channelId),
    })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ settings, channel }) => {
          this.channel.set(channel);
          this.apply(settings);
          this.loading.set(false);
        },
        error: () => {
          this.loading.set(false);
          this.loadFailed.set(true);
        },
      });
  }

  /** Fills the form from the server state; areas the web chat no longer offers are left out. */
  private apply(settings: AssistantSettings): void {
    this.settings.set(settings);
    const offered = new Set(this.channel()?.teamIds ?? []);
    this.form.reset({
      enabled: settings.enabled,
      name: settings.name,
      mode: settings.mode,
      teamIds: settings.teamIds.filter((id) => offered.has(id)),
      instructions: settings.instructions,
      knowledge: settings.knowledge,
      maxReplies: settings.maxReplies,
    });
  }

  private showSaveError(error: unknown): void {
    if (statusOf(error) === 400) {
      const errors = fieldErrorsOf(error, [
        'enabled',
        'name',
        'instructions',
        'knowledge',
        'teamIds',
        'mode',
        'maxReplies',
      ] as const);
      if (Object.keys(errors).length > 0) {
        this.serverErrors.set(errors);
        return;
      }
    }
    this.actionError.set(failureMessage(error, SAVE_ERROR_MESSAGE));
  }

  private addTurns(visitorText: string, name: string, reply: AssistantTestReply): void {
    const added: TestTurn[] = [{ kind: 'message', role: 'CONTACT', name: '', text: visitorText }];
    if (reply.reply) {
      added.push({ kind: 'message', role: 'AI', name, text: reply.reply });
    }
    if (reply.handoff) {
      added.push({ kind: 'handoff', text: handoffLine(reply.handoff) });
    }
    this.turns.update((list) => [...list, ...added]);
    this.visitorText.reset('');
    if (reply.handoff) {
      this.visitorText.disable();
    }
  }

  private resetTest(): void {
    this.turns.set([]);
    this.testError.set(null);
    this.visitorText.enable();
    this.visitorText.reset('');
  }

  private clearMessages(): void {
    this.notice.set(null);
    this.actionError.set(null);
  }
}
