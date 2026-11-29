package cl.relay.platform.internal;

import cl.relay.organizations.OrganizationService;
import cl.relay.organizations.OrganizationSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Organizations of Relay, managed by platform admins only (the chain allows nothing else on this host). */
@RestController
@RequestMapping(PlatformOrganizationsController.PATH)
class PlatformOrganizationsController {

    static final String PATH = "/api/platform/organizations";

    record CreateOrganizationRequest(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 120, message = "Usa como máximo 120 caracteres.")
            String name,

            @NotBlank(message = "Escribe el identificador.")
            @Size(min = 3, max = 40, message = "Usa entre 3 y 40 caracteres.")
            @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Usa solo minúsculas, números y guiones.")
            String slug,

            @NotNull(message = "Escribe los datos del propietario.") @Valid
            OwnerRequest owner) {}

    record OwnerRequest(
            @NotBlank(message = "Escribe el nombre.") @Size(max = 120, message = "Usa como máximo 120 caracteres.")
            String name,

            @NotBlank(message = "Escribe el correo.")
            @Email(message = "Revisa el correo.")
            @Size(max = 254, message = "Revisa el correo.")
            String email,

            @Size(max = 200, message = "Usa entre 10 y 64 caracteres.")
            String password) {}

    private final OrganizationService organizations;
    private final OrganizationOnboarding onboarding;

    PlatformOrganizationsController(OrganizationService organizations, OrganizationOnboarding onboarding) {
        this.organizations = organizations;
        this.onboarding = onboarding;
    }

    @GetMapping
    List<OrganizationSummary> list() {
        return organizations.list();
    }

    @GetMapping("/{id}")
    OrganizationSummary get(@PathVariable UUID id) {
        return organizations.get(id);
    }

    @PostMapping
    ResponseEntity<OrganizationOnboarding.Result> create(@Valid @RequestBody CreateOrganizationRequest body) {
        OrganizationOnboarding.Owner owner = new OrganizationOnboarding.Owner(
                body.owner().name(), body.owner().email(), body.owner().password());
        OrganizationOnboarding.Result created = onboarding.create(body.name(), body.slug(), owner);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{id}/suspend")
    OrganizationSummary suspend(@PathVariable UUID id) {
        return organizations.suspend(id);
    }

    @PostMapping("/{id}/reactivate")
    OrganizationSummary reactivate(@PathVariable UUID id) {
        return organizations.reactivate(id);
    }
}
