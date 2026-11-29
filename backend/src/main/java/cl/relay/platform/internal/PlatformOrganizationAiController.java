package cl.relay.platform.internal;

import cl.relay.ai.AiMessage;
import cl.relay.ai.AiModelTier;
import cl.relay.ai.AiPurpose;
import cl.relay.ai.AiRequest;
import cl.relay.ai.AiResult;
import cl.relay.ai.AiService;
import cl.relay.ai.AiStatus;
import cl.relay.organizations.OrganizationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Whether an organization may use AI, its monthly token limit and a connection test (platform admins only). */
@RestController
@RequestMapping(PlatformOrganizationsController.PATH + "/{id}/ai")
class PlatformOrganizationAiController {

    record AiSettingsRequest(
            @NotNull(message = "Indica si la IA queda activa.")
            Boolean enabled,

            @NotNull(message = "Escribe el tope mensual.")
            @Min(value = 0, message = "Usa un número entre 0 y 1.000.000.000.")
            @Max(value = 1_000_000_000, message = "Usa un número entre 0 y 1.000.000.000.")
            Integer monthlyTokenLimit) {}

    record AiView(boolean configured, boolean enabled, int monthlyTokenLimit, long usedThisMonth, boolean available) {

        static AiView of(AiStatus status) {
            return new AiView(
                    status.configured(),
                    status.enabled(),
                    status.monthlyTokenLimit(),
                    status.usedThisMonth(),
                    status.available());
        }
    }

    record ConnectionTest(String model, String reply) {}

    private final OrganizationService organizations;
    private final AiService ai;

    PlatformOrganizationAiController(OrganizationService organizations, AiService ai) {
        this.organizations = organizations;
        this.ai = ai;
    }

    @GetMapping
    AiView get(@PathVariable UUID id) {
        organizations.get(id);
        return AiView.of(ai.status(id));
    }

    @PutMapping
    AiView update(@PathVariable UUID id, @Valid @RequestBody AiSettingsRequest body) {
        organizations.get(id);
        return AiView.of(ai.configure(id, body.enabled(), body.monthlyTokenLimit()));
    }

    /** One tiny call, counted in the organization's usage, to check the key and the model. */
    @PostMapping("/test")
    ConnectionTest test(@PathVariable UUID id) {
        organizations.get(id);
        AiResult result = ai.complete(
                id,
                AiPurpose.CONNECTION_TEST,
                AiRequest.text(
                        AiModelTier.FAST,
                        "Eres una prueba de conexión. Responde solo con la palabra: listo",
                        List.of(AiMessage.user("¿Estás ahí?")),
                        16));
        return new ConnectionTest(result.model(), result.text());
    }
}
