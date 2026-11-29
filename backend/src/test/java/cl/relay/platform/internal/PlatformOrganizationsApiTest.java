package cl.relay.platform.internal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.organizations.NewOrganization;
import cl.relay.organizations.OrganizationService;
import cl.relay.organizations.OrganizationSummary;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class PlatformOrganizationsApiTest {

    private static final String PATH = "/api/platform/organizations";
    private static final String PLATFORM_HOST = "plataforma.localhost";
    private static final String PANEL_HOST = "app.localhost";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrganizationService organizations;

    @Test
    void platformAdminListsOrganizations() throws Exception {
        mvc.perform(get(PATH).with(onHost(PLATFORM_HOST)).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void platformAdminCreatesAnOrganization() throws Exception {
        String slug = uniqueSlug();

        mvc.perform(post(PATH)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Tienda Norte", slug)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.organization.id").exists())
                .andExpect(jsonPath("$.organization.name").value("Tienda Norte"))
                .andExpect(jsonPath("$.organization.slug").value(slug))
                .andExpect(jsonPath("$.organization.status").value("ACTIVE"))
                .andExpect(jsonPath("$.organization.createdAt").exists())
                .andExpect(jsonPath("$.ownerExistingUser").value(false))
                .andExpect(jsonPath("$.invitationLink").doesNotExist());
    }

    @Test
    void invalidBodyReturnsFieldMessages() throws Exception {
        mvc.perform(post(PATH)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("", "Mi Tienda")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Datos inválidos"))
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."))
                .andExpect(jsonPath("$.errors.slug").value("Usa solo minúsculas, números y guiones."));
    }

    @Test
    void blankFieldsSayTheyAreMissing() throws Exception {
        mvc.perform(post(PATH)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."))
                .andExpect(jsonPath("$.errors.slug").value("Escribe el identificador."));
    }

    @Test
    void duplicateSlugReturnsConflict() throws Exception {
        String slug = uniqueSlug();
        organizations.create(new NewOrganization("Original", slug));

        mvc.perform(post(PATH)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Copia", slug)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe una organización con ese identificador."));
    }

    @Test
    void suspendAndReactivateReturnTheOrganization() throws Exception {
        OrganizationSummary org = organizations.create(new NewOrganization("Pausa", uniqueSlug()));

        mvc.perform(post(PATH + "/" + org.id() + "/suspend")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mvc.perform(post(PATH + "/" + org.id() + "/reactivate")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void unknownOrganizationReturnsNotFound() throws Exception {
        mvc.perform(post(PATH + "/" + UUID.randomUUID() + "/suspend")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("La organización no existe."));
    }

    @Test
    void anonymousRequestIsUnauthorized() throws Exception {
        mvc.perform(get(PATH).with(onHost(PLATFORM_HOST))).andExpect(status().isUnauthorized());
    }

    @Test
    void mutatingRequestWithoutCsrfIsForbidden() throws Exception {
        mvc.perform(post(PATH)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Sin token", uniqueSlug())))
                .andExpect(status().isForbidden());
    }

    @Test
    void platformAdminCannotUseTheApiOnThePanelHost() throws Exception {
        mvc.perform(get(PATH).with(onHost(PANEL_HOST)).with(admin())).andExpect(status().isForbidden());
    }

    private static RequestPostProcessor onHost(String host) {
        return request -> {
            request.setServerName(host);
            return request;
        };
    }

    private static RequestPostProcessor admin() {
        return user("platform:admin@relay.local").roles("PLATFORM_ADMIN");
    }

    private static String body(String name, String slug) {
        return "{\"name\":\"" + name + "\",\"slug\":\"" + slug + "\",\"owner\":{\"name\":\"Dueña\","
                + "\"email\":\"owner-" + UUID.randomUUID() + "@relay.test\",\"password\":\"temporal-clave-1\"}}";
    }

    private static String uniqueSlug() {
        return "api-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
