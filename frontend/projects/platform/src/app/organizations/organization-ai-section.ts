import { DecimalPipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RlAlert, RlBadge, RlButton, RlControl, RlField, RlSection, RlSwitch } from '@relay/shared';
import { PlatformApi } from '../api/platform-api';
import { OrganizationAi } from '../api/models';
import { fieldErrorsOf, problemOf } from '../api/problem-detail';

/** Whether the organization may use AI, its monthly token limit, this month's usage and a connection test. */
@Component({
  selector: 'rl-organization-ai-section',
  imports: [DecimalPipe, RlAlert, RlBadge, RlButton, RlControl, RlField, RlSection, RlSwitch],
  templateUrl: './organization-ai-section.html',
  styleUrl: './organization-ai-section.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationAiSection {
  readonly organizationId = input.required<string>();

  private readonly api = inject(PlatformApi);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly ai = signal<OrganizationAi | null>(null);
  protected readonly loadFailed = signal(false);
  protected readonly enabled = signal(false);
  protected readonly limit = signal('');
  protected readonly limitError = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly testing = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  /** Why AI is or is not available, in that order: no key, switched off, limit spent. */
  protected readonly stateLabel = computed(() => {
    const ai = this.ai();
    if (!ai) {
      return '';
    }
    if (!ai.configured) {
      return 'Sin clave';
    }
    if (!ai.enabled) {
      return 'Apagada';
    }
    return ai.available ? 'Disponible' : 'Sin cupo';
  });

  /** Share of the monthly limit already spent, 0 to 100. */
  protected readonly usedPercent = computed(() => {
    const ai = this.ai();
    if (!ai || ai.monthlyTokenLimit === 0) {
      return ai && ai.usedThisMonth > 0 ? 100 : 0;
    }
    return Math.min(100, Math.round((ai.usedThisMonth / ai.monthlyTokenLimit) * 100));
  });

  constructor() {
    effect(() => {
      const id = this.organizationId();
      untracked(() => this.load(id));
    });
  }

  protected save(event: Event): void {
    event.preventDefault();
    const limit = Number(this.limit().replace(/\./g, '').trim());
    if (!Number.isInteger(limit) || limit < 0 || limit > 1_000_000_000) {
      this.limitError.set('Usa un número entre 0 y 1.000.000.000.');
      return;
    }
    this.limitError.set(null);
    this.notice.set(null);
    this.error.set(null);
    this.saving.set(true);
    this.api
      .updateOrganizationAi(this.organizationId(), {
        enabled: this.enabled(),
        monthlyTokenLimit: limit,
      })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (ai) => {
          this.apply(ai);
          this.saving.set(false);
          this.notice.set(ai.enabled ? 'IA activada.' : 'IA apagada.');
        },
        error: (failure: unknown) => {
          this.saving.set(false);
          const fields = fieldErrorsOf(problemOf(failure), ['monthlyTokenLimit'] as const);
          if (fields.monthlyTokenLimit) {
            this.limitError.set(fields.monthlyTokenLimit);
          } else {
            this.error.set('No pudimos guardar la configuración de IA. Inténtalo de nuevo.');
          }
        },
      });
  }

  protected test(): void {
    this.notice.set(null);
    this.error.set(null);
    this.testing.set(true);
    this.api
      .testOrganizationAi(this.organizationId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (result) => {
          this.testing.set(false);
          this.notice.set(`Conexión correcta con ${result.model}. Respondió: "${result.reply}".`);
          this.load(this.organizationId());
        },
        error: (failure: unknown) => {
          this.testing.set(false);
          this.error.set(problemOf(failure).detail ?? 'No pudimos probar la conexión.');
        },
      });
  }

  protected valueOf(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  protected checkedOf(event: Event): boolean {
    return (event.target as HTMLInputElement).checked;
  }

  private load(id: string): void {
    this.loadFailed.set(false);
    this.api
      .organizationAi(id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (ai) => this.apply(ai),
        error: () => this.loadFailed.set(true),
      });
  }

  private apply(ai: OrganizationAi): void {
    this.ai.set(ai);
    this.enabled.set(ai.enabled);
    this.limit.set(String(ai.monthlyTokenLimit));
  }
}
