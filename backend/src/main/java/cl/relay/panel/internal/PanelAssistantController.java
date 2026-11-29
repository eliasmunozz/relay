package cl.relay.panel.internal;

import cl.relay.ai.AiService;
import cl.relay.ai.AiStatus;
import cl.relay.ai.AiUnavailableException;
import cl.relay.assistant.AssistantMode;
import cl.relay.assistant.AssistantSettings;
import cl.relay.assistant.AssistantSiteNotFoundException;
import cl.relay.assistant.AssistantTestRequest;
import cl.relay.assistant.AssistantUpdate;
import cl.relay.assistant.Assistants;
import cl.relay.assistant.InvalidAssistantException;
import cl.relay.members.Membership;
import cl.relay.web.Problems;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The AI assistant of a site: its settings and a test on the unsaved form. Owners and admins only (the chain allows
 * no one else under /api/panel/sites).
 */
@RestController
@RequestMapping("/api/panel/sites/{siteId}/assistant")
class PanelAssistantController {

    /**
     * The settings with what the panel needs to say about AI: whether it can be used now, and why not.
     *
     * @param aiReason NOT_CONFIGURED, DISABLED or LIMIT_REACHED (null when AI is available)
     */
    record AssistantView(
            UUID siteId,
            boolean enabled,
            String name,
            String instructions,
            String knowledge,
            List<UUID> teamIds,
            AssistantMode mode,
            int maxReplies,
            boolean aiAvailable,
            @Nullable String aiReason) {

        static AssistantView of(AssistantSettings settings, AiStatus status) {
            return new AssistantView(
                    settings.siteId(),
                    settings.enabled(),
                    settings.name(),
                    settings.instructions(),
                    settings.knowledge(),
                    settings.teamIds(),
                    settings.mode(),
                    settings.maxReplies(),
                    status.available(),
                    reasonOf(status));
        }
    }

    private final Assistants assistants;
    private final AiService ai;

    PanelAssistantController(Assistants assistants, AiService ai) {
        this.assistants = assistants;
        this.ai = ai;
    }

    @GetMapping
    AssistantView get(@CurrentMember Membership member, @PathVariable UUID siteId) {
        return AssistantView.of(
                assistants.settings(member.organizationId(), siteId), ai.status(member.organizationId()));
    }

    @PutMapping
    AssistantView update(
            @CurrentMember Membership member, @PathVariable UUID siteId, @RequestBody AssistantUpdate request) {
        AssistantSettings saved = assistants.update(member.organizationId(), siteId, request);
        return AssistantView.of(saved, ai.status(member.organizationId()));
    }

    /** Runs the unsaved form on a short conversation and returns what the visitor would read. */
    @PostMapping("/test")
    Assistants.TestReply test(
            @CurrentMember Membership member, @PathVariable UUID siteId, @RequestBody AssistantTestRequest request) {
        return assistants.test(member.organizationId(), siteId, request);
    }

    @ExceptionHandler(InvalidAssistantException.class)
    ResponseEntity<ProblemDetail> invalid(InvalidAssistantException e) {
        return Problems.invalid(e.errors());
    }

    @ExceptionHandler(AssistantSiteNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No existe", "Ese sitio no existe.");
    }

    @ExceptionHandler(AiUnavailableException.class)
    ResponseEntity<ProblemDetail> aiUnavailable(AiUnavailableException e) {
        if (e.reason() == AiUnavailableException.Reason.API_ERROR) {
            return Problems.of(
                    HttpStatus.BAD_GATEWAY,
                    "No se pudo probar",
                    "La IA no respondió como esperábamos. Inténtalo de nuevo en unos minutos.");
        }
        String detail = switch (e.reason()) {
            case LIMIT_REACHED -> "Tu organización llegó a su tope mensual de IA. Se renueva a comienzo de mes.";
            case DISABLED -> "La IA no está activada para tu organización. Pídela al equipo de Relay.";
            default -> "La IA no está disponible en este momento.";
        };
        return Problems.of(HttpStatus.CONFLICT, "IA no disponible", detail);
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
}
