import { NgTemplateOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  RlAlert,
  RlBarList,
  RlButton,
  RlColumnChart,
  RlControl,
  RlEmptyState,
  RlField,
  RlFold,
  RlPage,
  RlSection,
  RlSplitBar,
} from '@relay/shared';
import { Subscription, finalize } from 'rxjs';
import { PanelApi } from '../api/panel-api';
import {
  AnalysisRun,
  InsightReport,
  InsightsStatus,
  ReportFilter,
  ReportSummary,
  StructureView,
} from '../api/models';
import { problemOf } from '../api/problem';
import { SessionState } from '../api/session-state';
import { canManageSettings } from '../settings/settings-rules';
import {
  DEFAULT_PERIOD,
  PERIOD_OPTIONS,
  ReportPeriod,
  aiUnavailableText,
  analyzedNotice,
  generatedLine,
  isReportPeriod,
  pendingText,
  reportFilter,
  reportMeta,
  siteOptions,
  summaryView,
  teamOptions,
} from './report-rules';

const LOAD_ERROR_MESSAGE = 'No pudimos cargar todos los datos de los reportes. Inténtalo de nuevo.';
const SUMMARY_ERROR_MESSAGE =
  'No pudimos calcular los números de este periodo. Inténtalo de nuevo.';
const ANALYZE_ERROR_MESSAGE = 'No pudimos analizar. Inténtalo de nuevo.';
const REPORT_ERROR_MESSAGE = 'No pudimos generar el informe. Inténtalo de nuevo.';

/** Conversation numbers, reports and the AI status, for OWNER and ADMIN. */
@Component({
  selector: 'rl-reports-page',
  imports: [
    NgTemplateOutlet,
    RlAlert,
    RlBarList,
    RlButton,
    RlColumnChart,
    RlControl,
    RlEmptyState,
    RlField,
    RlFold,
    RlPage,
    RlSection,
    RlSplitBar,
  ],
  templateUrl: './reports-page.html',
  styleUrl: './reports-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportsPage {
  private readonly api = inject(PanelApi);
  private readonly session = inject(SessionState);
  private readonly destroyRef = inject(DestroyRef);
  private summaryRequest: Subscription | null = null;

  protected readonly allowed = computed(() => canManageSettings(this.session.role()));

  protected readonly periodOptions = PERIOD_OPTIONS;
  protected readonly pendingLine = pendingText;
  protected readonly metaOf = reportMeta;
  protected readonly generatedOf = generatedLine;

  protected readonly period = signal<ReportPeriod>(DEFAULT_PERIOD);
  protected readonly siteId = signal<string | null>(null);
  protected readonly teamId = signal<string | null>(null);
  private readonly structure = signal<StructureView | null>(null);
  protected readonly sites = computed(() => siteOptions(this.structure()));
  protected readonly teams = computed(() => teamOptions(this.structure()));

  protected readonly status = signal<InsightsStatus | null>(null);
  protected readonly aiAvailable = computed(() => this.status()?.aiAvailable ?? false);
  protected readonly aiText = computed(() => aiUnavailableText(this.status()?.aiReason ?? null));
  protected readonly analyzing = signal(false);
  protected readonly analyzeNotice = signal<string | null>(null);
  protected readonly analyzeError = signal<string | null>(null);

  protected readonly summary = signal<ReportSummary | null>(null);
  protected readonly view = computed(() => {
    const data = this.summary();
    return data ? summaryView(data) : null;
  });
  protected readonly summaryLoading = signal(true);
  protected readonly summaryError = signal<string | null>(null);
  protected readonly loadError = signal<string | null>(null);

  protected readonly reports = signal<readonly InsightReport[]>([]);
  protected readonly generating = signal(false);
  protected readonly reportError = signal<string | null>(null);
  protected readonly canGenerate = computed(
    () =>
      this.aiAvailable() &&
      !this.summaryLoading() &&
      !this.generating() &&
      (this.view()?.analyzed ?? 0) > 0,
  );

  constructor() {
    // Other roles never reach the API: the page only says who may read it.
    if (this.allowed()) {
      this.load();
    }
  }

  protected load(): void {
    this.loadError.set(null);
    this.loadStructure();
    this.loadStatus();
    this.loadReports();
    this.reloadSummary();
  }

  protected selectPeriod(value: string): void {
    if (isReportPeriod(value)) {
      this.period.set(value);
      this.reloadSummary();
    }
  }

  protected selectSite(value: string): void {
    this.siteId.set(value || null);
    this.reloadSummary();
  }

  protected selectTeam(value: string): void {
    this.teamId.set(value || null);
    this.reloadSummary();
  }

  protected analyzeNow(): void {
    if (this.analyzing()) {
      return;
    }
    this.analyzing.set(true);
    this.analyzeNotice.set(null);
    this.analyzeError.set(null);
    this.api
      .analyzeNow()
      .pipe(
        finalize(() => this.analyzing.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (run: AnalysisRun) => {
          this.analyzeNotice.set(analyzedNotice(run.analyzed));
          this.loadStatus();
          this.reloadSummary();
        },
        error: (error: unknown) => {
          this.analyzeError.set(problemOf(error).detail || ANALYZE_ERROR_MESSAGE);
        },
      });
  }

  protected generate(): void {
    if (!this.canGenerate()) {
      return;
    }
    this.generating.set(true);
    this.reportError.set(null);
    this.api
      .generateReport(this.currentFilter())
      .pipe(
        finalize(() => this.generating.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (report) => this.reports.update((list) => [report, ...list]),
        error: (error: unknown) => {
          this.reportError.set(problemOf(error).detail || REPORT_ERROR_MESSAGE);
        },
      });
  }

  /** Fetches the summary of the filters on show; a newer request replaces an older one. */
  protected reloadSummary(): void {
    this.summaryRequest?.unsubscribe();
    this.summaryLoading.set(true);
    this.summaryError.set(null);
    this.summaryRequest = this.api
      .reportSummary(this.currentFilter())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (data) => {
          this.summary.set(data);
          this.summaryLoading.set(false);
        },
        error: () => {
          this.summary.set(null);
          this.summaryLoading.set(false);
          this.summaryError.set(SUMMARY_ERROR_MESSAGE);
        },
      });
  }

  private currentFilter(): ReportFilter {
    return reportFilter(this.period(), this.siteId(), this.teamId(), new Date());
  }

  private loadStructure(): void {
    this.api
      .structure()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (structure) => this.structure.set(structure),
        error: () => this.loadError.set(LOAD_ERROR_MESSAGE),
      });
  }

  private loadStatus(): void {
    this.api
      .insightsStatus()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (status) => this.status.set(status),
        error: () => this.loadError.set(LOAD_ERROR_MESSAGE),
      });
  }

  private loadReports(): void {
    this.api
      .insightReports()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (reports) => this.reports.set(reports),
        error: () => this.loadError.set(LOAD_ERROR_MESSAGE),
      });
  }
}
