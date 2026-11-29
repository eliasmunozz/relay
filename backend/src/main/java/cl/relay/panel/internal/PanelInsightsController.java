package cl.relay.panel.internal;

import cl.relay.ai.AiService;
import cl.relay.ai.AiStatus;
import cl.relay.ai.AiUnavailableException;
import cl.relay.insights.ConversationAnalyzer;
import cl.relay.insights.InsightCategories;
import cl.relay.insights.InsightCategory;
import cl.relay.insights.InsightCategoryNotFoundException;
import cl.relay.insights.InsightReport;
import cl.relay.insights.InsightReports;
import cl.relay.insights.InvalidInsightCategoryException;
import cl.relay.insights.InvalidReportFilterException;
import cl.relay.insights.NothingToReportException;
import cl.relay.insights.ReportFilter;
import cl.relay.insights.ReportSummary;
import cl.relay.members.Membership;
import cl.relay.web.Problems;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Categories of the conversation analysis, running it on demand and the reports built on it; owners and admins only
 * (see the chain).
 */
@RestController
@RequestMapping("/api/panel/insights")
class PanelInsightsController {

    /** Conversations analyzed by one click at most. */
    private static final int ANALYZE_NOW_LIMIT = 50;

    /** Days of the period when the panel does not send one. */
    private static final int DEFAULT_DAYS = 30;

    record CategoryRequest(@Nullable String name, @Nullable String description) {}

    record ReportRequest(
            @Nullable LocalDate from,
            @Nullable LocalDate to,
            @Nullable UUID siteId,
            @Nullable UUID teamId) {}

    /**
     * @param aiAvailable whether the organization can use AI now
     * @param aiReason why not, for the panel: NOT_CONFIGURED, DISABLED or LIMIT_REACHED (null when available)
     */
    record InsightsStatus(boolean aiAvailable, @Nullable String aiReason, int pending) {}

    private final InsightCategories categories;
    private final ConversationAnalyzer analyzer;
    private final InsightReports reports;
    private final AiService ai;

    PanelInsightsController(
            InsightCategories categories, ConversationAnalyzer analyzer, InsightReports reports, AiService ai) {
        this.categories = categories;
        this.analyzer = analyzer;
        this.reports = reports;
        this.ai = ai;
    }

    @GetMapping("/categories")
    List<InsightCategory> categories(@CurrentMember Membership member) {
        return categories.list(member.organizationId());
    }

    @PostMapping("/categories")
    ResponseEntity<InsightCategory> create(@CurrentMember Membership member, @RequestBody CategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(categories.create(member.organizationId(), request.name(), request.description()));
    }

    @PutMapping("/categories/{id}")
    InsightCategory update(
            @CurrentMember Membership member, @PathVariable UUID id, @RequestBody CategoryRequest request) {
        return categories.update(member.organizationId(), id, request.name(), request.description());
    }

    @DeleteMapping("/categories/{id}")
    ResponseEntity<Void> delete(@CurrentMember Membership member, @PathVariable UUID id) {
        categories.delete(member.organizationId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/status")
    InsightsStatus status(@CurrentMember Membership member) {
        AiStatus status = ai.status(member.organizationId());
        return new InsightsStatus(status.available(), reasonOf(status), analyzer.pendingCount(member.organizationId()));
    }

    /** Analyzes a batch now instead of waiting for the background job. */
    @PostMapping("/analyze")
    ResponseEntity<?> analyze(@CurrentMember Membership member) {
        AiStatus status = ai.status(member.organizationId());
        if (!status.available()) {
            return unavailable(reasonOf(status));
        }
        return ResponseEntity.ok(analyzer.analyzePending(member.organizationId(), ANALYZE_NOW_LIMIT));
    }

    /** The numbers of a period; by default the last 30 days. */
    @GetMapping("/summary")
    ReportSummary summary(
            @CurrentMember Membership member,
            @RequestParam(required = false) @Nullable LocalDate from,
            @RequestParam(required = false) @Nullable LocalDate to,
            @RequestParam(required = false) @Nullable UUID siteId,
            @RequestParam(required = false) @Nullable UUID teamId) {
        return reports.summary(member.organizationId(), filter(from, to, siteId, teamId));
    }

    @GetMapping("/reports")
    List<InsightReport> reports(@CurrentMember Membership member) {
        return reports.list(member.organizationId());
    }

    /** Asks the model for a written report of the period. */
    @PostMapping("/reports")
    ResponseEntity<InsightReport> generate(@CurrentMember Membership member, @RequestBody ReportRequest request) {
        InsightReport report = reports.generate(
                member.organizationId(),
                member.memberId(),
                filter(request.from(), request.to(), request.siteId(), request.teamId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(report);
    }

    private static ReportFilter filter(
            @Nullable LocalDate from, @Nullable LocalDate to, @Nullable UUID siteId, @Nullable UUID teamId) {
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.minusDays(DEFAULT_DAYS - 1L) : from;
        return new ReportFilter(start, end, siteId, teamId);
    }

    private static @Nullable String reasonOf(AiStatus status) {
        if (!status.configured()) {
            return "NOT_CONFIGURED";
        }
        if (!status.enabled()) {
            return "DISABLED";
        }
        return status.available() ? null : "LIMIT_REACHED";
    }

    private static ResponseEntity<ProblemDetail> unavailable(@Nullable String reason) {
        String detail = switch (reason == null ? "" : reason) {
            case "LIMIT_REACHED" -> "Tu organización llegó a su tope mensual de IA. Se renueva a comienzo de mes.";
            case "DISABLED" -> "La IA no está activada para tu organización. Pídela al equipo de Relay.";
            default -> "La IA no está disponible en este momento.";
        };
        return Problems.of(HttpStatus.CONFLICT, "IA no disponible", detail);
    }

    @ExceptionHandler(AiUnavailableException.class)
    ResponseEntity<ProblemDetail> aiUnavailable(AiUnavailableException e) {
        if (e.reason() == AiUnavailableException.Reason.API_ERROR) {
            return Problems.of(
                    HttpStatus.BAD_GATEWAY,
                    "No se pudo generar",
                    "La IA no respondió como esperábamos. Inténtalo de nuevo en unos minutos.");
        }
        return unavailable(e.reason().name());
    }

    @ExceptionHandler(NothingToReportException.class)
    ResponseEntity<ProblemDetail> nothingToReport() {
        return Problems.of(HttpStatus.CONFLICT, "Sin datos", "Aún no hay conversaciones analizadas en este periodo.");
    }

    @ExceptionHandler(InvalidReportFilterException.class)
    ResponseEntity<ProblemDetail> invalidFilter(InvalidReportFilterException e) {
        return Problems.of(HttpStatus.BAD_REQUEST, "Periodo no válido", e.getMessage());
    }

    @ExceptionHandler(InvalidInsightCategoryException.class)
    ResponseEntity<ProblemDetail> invalid(InvalidInsightCategoryException e) {
        return Problems.invalid(e.field(), e.getMessage());
    }

    @ExceptionHandler(InsightCategoryNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No existe", "Esa categoría no existe.");
    }
}
