package cl.relay.platform.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.platform.internal.OrganizationOnboarding.Owner;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class PlatformOrganizationMembersApiTest {

    private static final String PLATFORM_HOST = "plataforma.localhost";
    private static final String ORGANIZATIONS = "/api/platform/organizations";
    private static final String TEMPORARY = "temporal-clave-1";
    private static final String EXISTING_PASSWORD = "clave-existente-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrganizationOnboarding onboarding;

    @Autowired
    private UserAccounts users;

    @Test
    void ownerWithPasswordIsCreatedAsOwnerMember() throws Exception {
        String ownerEmail = uniqueEmail();
        MvcResult created = mvc.perform(post(ORGANIZATIONS)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(ownerEmail, TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerExistingUser").value(false))
                .andExpect(jsonPath("$.invitationLink").value(nullValue()))
                .andReturn();
        String organizationId = organizationIdOf(created);

        MvcResult members = mvc.perform(get(ORGANIZATIONS + "/" + organizationId + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andExpect(status().isOk())
                .andReturn();
        Map<String, Object> owner = rowWith(members, ownerEmail);
        assertThat(owner.get("role")).isEqualTo("OWNER");
        assertThat(owner.get("status")).isEqualTo("ACTIVE");
        assertThat(owner.get("name")).isEqualTo("Dueña");
    }

    @Test
    void ownerWithoutPasswordGetsAnInvitationLink() throws Exception {
        String ownerEmail = uniqueEmail();
        MvcResult created = mvc.perform(post(ORGANIZATIONS)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(ownerEmail, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerExistingUser").value(false))
                .andExpect(jsonPath("$.invitationLink").value(startsWith("https://app.localhost/invitacion#t=")))
                .andReturn();
        String organizationId = organizationIdOf(created);

        mvc.perform(get(ORGANIZATIONS + "/" + organizationId + "/invitations")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value(ownerEmail))
                .andExpect(jsonPath("$[0].role").value("OWNER"));
    }

    @Test
    void existingAccountIsAddedAsOwnerWithoutLinkAndKeepsItsName() throws Exception {
        String ownerEmail = uniqueEmail();
        users.create("Ana Existente", ownerEmail, EXISTING_PASSWORD, false);

        MvcResult created = mvc.perform(post(ORGANIZATIONS)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(ownerEmail, null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerExistingUser").value(true))
                .andExpect(jsonPath("$.invitationLink").value(nullValue()))
                .andReturn();

        MvcResult members = mvc.perform(get(ORGANIZATIONS + "/" + organizationIdOf(created) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andReturn();
        Map<String, Object> owner = rowWith(members, ownerEmail);
        assertThat(owner.get("role")).isEqualTo("OWNER");
        assertThat(owner.get("name")).isEqualTo("Ana Existente");
    }

    @Test
    void invalidOwnerFieldsAreReportedAsNestedFields() throws Exception {
        mvc.perform(post(ORGANIZATIONS)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Tienda\",\"slug\":\"" + uniqueSlug()
                                + "\",\"owner\":{\"name\":\"\",\"email\":\"no-es-correo\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['owner.name']").value("Escribe el nombre."))
                .andExpect(jsonPath("$.errors['owner.email']").value("Revisa el correo."));
    }

    @Test
    void shortOwnerPasswordIsRejectedBeforeAnythingIsCreated() throws Exception {
        String slug = uniqueSlug();
        mvc.perform(post(ORGANIZATIONS)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBodyWith(slug, uniqueEmail(), "corta")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['owner.password']").value("Usa entre 10 y 64 caracteres."));

        // The slug was not taken: the same request with a valid password creates the organization
        mvc.perform(post(ORGANIZATIONS)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBodyWith(slug, uniqueEmail(), TEMPORARY)))
                .andExpect(status().isCreated());
    }

    @Test
    void platformAddsAnAdminAndAnAgent() throws Exception {
        String organizationId = createOrganization();

        mvc.perform(post(organizationPath(organizationId) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newMemberBody("Admin Nueva", uniqueEmail(), "ADMIN", TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.role").value("ADMIN"))
                .andExpect(jsonPath("$.existingUser").value(false));

        mvc.perform(post(organizationPath(organizationId) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newMemberBody("Agente Nuevo", uniqueEmail(), "AGENT", TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.role").value("AGENT"));
    }

    @Test
    void secondOwnerIsRejectedWhileTheOrganizationHasOne() throws Exception {
        String organizationId = createOrganization();

        mvc.perform(post(organizationPath(organizationId) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newMemberBody("Otra Dueña", uniqueEmail(), "OWNER", TEMPORARY)))
                .andExpect(status().isForbidden());
    }

    @Test
    void existingAccountIsAddedWithItsOwnNameAndPassword() throws Exception {
        String organizationId = createOrganization();
        String email = uniqueEmail();
        users.create("Carla Existente", email, EXISTING_PASSWORD, false);

        mvc.perform(post(organizationPath(organizationId) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newMemberBody("Otro Nombre", email, "AGENT", TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.existingUser").value(true))
                .andExpect(jsonPath("$.member.name").value("Carla Existente"));
    }

    @Test
    void temporaryPasswordClosesTheMembersAccess() throws Exception {
        String organizationId = createOrganization();
        String email = uniqueEmail();
        users.create("Diego Existente", email, EXISTING_PASSWORD, false);
        mvc.perform(post(organizationPath(organizationId) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newMemberBody("Diego", email, "AGENT", TEMPORARY)))
                .andExpect(status().isCreated());
        String memberId = memberIdOf(organizationId, email);

        mvc.perform(put(organizationPath(organizationId) + "/members/" + memberId + "/password")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"otra-temporal-2\"}"))
                .andExpect(status().isNoContent());

        assertThat(users.findByEmail(email).orElseThrow().mustChangePassword()).isTrue();
    }

    @Test
    void platformCanSetATemporaryPasswordOfTheOwner() throws Exception {
        String ownerEmail = uniqueEmail();
        String organizationId = createOrganizationWithOwner(ownerEmail);
        String ownerId = memberIdOf(organizationId, ownerEmail);

        mvc.perform(put(organizationPath(organizationId) + "/members/" + ownerId + "/password")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"otra-temporal-2\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void passwordOfAnUnknownMemberIsNotFound() throws Exception {
        String organizationId = createOrganization();

        mvc.perform(put(organizationPath(organizationId) + "/members/" + UUID.randomUUID() + "/password")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"otra-temporal-2\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Esa persona o invitación no existe."));
    }

    @Test
    void invitationsAreListedCreatedAndDeleted() throws Exception {
        String organizationId = createOrganization();
        String email = uniqueEmail();

        MvcResult created = mvc.perform(post(organizationPath(organizationId) + "/invitations")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"role\":\"AGENT\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitation.email").value(email))
                .andExpect(jsonPath("$.invitation.role").value("AGENT"))
                .andExpect(jsonPath("$.link").value(startsWith("https://app.localhost/invitacion#t=")))
                .andReturn();
        String invitationId = JsonPath.read(created.getResponse().getContentAsString(), "$.invitation.id");

        mvc.perform(get(organizationPath(organizationId) + "/invitations")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email").value(hasItem(email)));

        mvc.perform(delete(organizationPath(organizationId) + "/invitations/" + invitationId)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf()))
                .andExpect(status().isNoContent());

        MvcResult after = mvc.perform(get(organizationPath(organizationId) + "/invitations")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(rows(after)).noneMatch(row -> email.equals(row.get("email")));
    }

    @Test
    void unknownOrganizationIsNotFound() throws Exception {
        String unknown = ORGANIZATIONS + "/" + UUID.randomUUID();

        mvc.perform(get(unknown + "/members").with(onHost(PLATFORM_HOST)).with(admin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("La organización no existe."));
        mvc.perform(post(unknown + "/invitations")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"role\":\"AGENT\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getOrganizationReturnsItsSummary() throws Exception {
        Owner owner = new Owner("Dueña", uniqueEmail(), TEMPORARY);
        String slug = uniqueSlug();
        String organizationId =
                onboarding.create("Tienda Sur", slug, owner).organization().id().toString();

        mvc.perform(get(ORGANIZATIONS + "/" + organizationId)
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(organizationId))
                .andExpect(jsonPath("$.slug").value(slug))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    /** An organization with a fresh owner (temporary password), created through the onboarding service. */
    private String createOrganization() {
        return createOrganizationWithOwner(uniqueEmail());
    }

    private String createOrganizationWithOwner(String ownerEmail) {
        return onboarding
                .create("Tienda " + uniqueSlug(), uniqueSlug(), new Owner("Dueña", ownerEmail, TEMPORARY))
                .organization()
                .id()
                .toString();
    }

    private static String organizationPath(String organizationId) {
        return ORGANIZATIONS + "/" + organizationId;
    }

    private String memberIdOf(String organizationId, String email) throws Exception {
        MvcResult result = mvc.perform(get(organizationPath(organizationId) + "/members")
                        .with(onHost(PLATFORM_HOST))
                        .with(admin()))
                .andExpect(status().isOk())
                .andReturn();
        return rowWith(result, email).get("id").toString();
    }

    private static String organizationIdOf(MvcResult created) throws Exception {
        return JsonPath.read(created.getResponse().getContentAsString(), "$.organization.id");
    }

    private static List<Map<String, Object>> rows(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$");
    }

    private static Map<String, Object> rowWith(MvcResult result, String email) throws Exception {
        return rows(result).stream()
                .filter(row -> email.equals(row.get("email")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No row with email " + email));
    }

    private static String createBody(String ownerEmail, String password) {
        return createBodyWith(uniqueSlug(), ownerEmail, password);
    }

    /** {@code password} null leaves the field out, which asks for an invitation link instead. */
    private static String createBodyWith(String slug, String ownerEmail, String password) {
        String passwordField = password == null ? "" : ",\"password\":\"" + password + "\"";
        return "{\"name\":\"Tienda " + slug + "\",\"slug\":\"" + slug + "\",\"owner\":{\"name\":\"Dueña\",\"email\":\""
                + ownerEmail + "\"" + passwordField + "}}";
    }

    private static String newMemberBody(String name, String email, String role, String password) {
        return "{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"role\":\"" + role + "\",\"password\":\""
                + password + "\"}";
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

    private static String uniqueSlug() {
        return "api-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String uniqueEmail() {
        return "persona-" + UUID.randomUUID() + "@relay.test";
    }
}
