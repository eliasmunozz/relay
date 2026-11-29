package cl.relay.panel.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.platform.internal.OrganizationOnboarding;
import cl.relay.platform.internal.OrganizationOnboarding.Owner;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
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

/**
 * The team API of the panel, through real logins. Owners are created by the onboarding service with a temporary
 * password, which {@link #activate} replaces (a temporary password only needs no current password to change); members
 * are created through the API the same way, then activated before they log in.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PanelTeamApiTest {

    private static final String PANEL_HOST = "app.localhost";
    private static final String MEMBERS = "/api/panel/members";
    private static final String INVITATIONS = "/api/panel/invitations";
    private static final String TEMPORARY = "temporal-clave-1";
    private static final String PASSWORD = "clave-de-prueba-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrganizationOnboarding onboarding;

    @Autowired
    private UserAccounts users;

    @Test
    void ownerListsTheMembersWithTheOwnerFirst() throws Exception {
        String ownerEmail = uniqueEmail();
        Cookie owner = newOrganization(ownerEmail);

        mvc.perform(get(MEMBERS).with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("OWNER"))
                .andExpect(jsonPath("$[0].email").value(ownerEmail))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    @Test
    void ownerCreatesAnAdminAndAnAgent() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());

        mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberBody("Ada Admin", uniqueEmail(), "ADMIN", TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.role").value("ADMIN"))
                .andExpect(jsonPath("$.member.status").value("ACTIVE"))
                .andExpect(jsonPath("$.existingUser").value(false));

        mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberBody("Ana Agente", uniqueEmail(), "AGENT", TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.member.role").value("AGENT"));
    }

    @Test
    void invalidMemberFieldsAreReported() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());

        mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"no-es-correo\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."))
                .andExpect(jsonPath("$.errors.email").value("Revisa el correo."))
                .andExpect(jsonPath("$.errors.role").value("Elige un rol."))
                .andExpect(jsonPath("$.errors.password").value("Escribe la contraseña."));
    }

    @Test
    void adminCannotCreateAnotherAdminButCanCreateAnAgent() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        Cookie admin = newMemberLogin(owner, "ADMIN", uniqueEmail());

        mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberBody("Otro Admin", uniqueEmail(), "ADMIN", TEMPORARY)))
                .andExpect(status().isForbidden());

        mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberBody("Agente", uniqueEmail(), "AGENT", TEMPORARY)))
                .andExpect(status().isCreated());
    }

    @Test
    void adminCannotDisableAnotherAdmin() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        Cookie admin = newMemberLogin(owner, "ADMIN", uniqueEmail());
        String otherAdminId = addMember(owner, "ADMIN", uniqueEmail());

        mvc.perform(post(MEMBERS + "/" + otherAdminId + "/disable")
                        .with(panel())
                        .with(csrf())
                        .cookie(admin))
                .andExpect(status().isForbidden());
    }

    @Test
    void agentCannotReachTheTeam() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        Cookie agent = newMemberLogin(owner, "AGENT", uniqueEmail());

        mvc.perform(get(MEMBERS).with(panel()).cookie(agent)).andExpect(status().isForbidden());
        mvc.perform(get(INVITATIONS).with(panel()).cookie(agent)).andExpect(status().isForbidden());
        mvc.perform(post(INVITATIONS)
                        .with(panel())
                        .with(csrf())
                        .cookie(agent)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"role\":\"AGENT\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void ownerChangesAnAgentToAdmin() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        String agentId = addMember(owner, "AGENT", uniqueEmail());

        mvc.perform(put(MEMBERS + "/" + agentId + "/role")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(agentId))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void nobodyActsOnTheOwner() throws Exception {
        String ownerEmail = uniqueEmail();
        Cookie owner = newOrganization(ownerEmail);
        Cookie admin = newMemberLogin(owner, "ADMIN", uniqueEmail());
        String ownerId = memberIdOf(owner, ownerEmail);

        mvc.perform(put(MEMBERS + "/" + ownerId + "/role")
                        .with(panel())
                        .with(csrf())
                        .cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"AGENT\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(MEMBERS + "/" + ownerId + "/disable")
                        .with(panel())
                        .with(csrf())
                        .cookie(admin))
                .andExpect(status().isForbidden());
        mvc.perform(put(MEMBERS + "/" + ownerId + "/password")
                        .with(panel())
                        .with(csrf())
                        .cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"otra-temporal-2\"}"))
                .andExpect(status().isForbidden());

        // Not even the owner: no role change or disabling of oneself
        mvc.perform(put(MEMBERS + "/" + ownerId + "/role")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(MEMBERS + "/" + ownerId + "/disable")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledAdminLosesTheTeamAtOnce() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        String adminEmail = uniqueEmail();
        Cookie admin = newMemberLogin(owner, "ADMIN", adminEmail);
        mvc.perform(get(MEMBERS).with(panel()).cookie(admin)).andExpect(status().isOk());
        String adminId = memberIdOf(owner, adminEmail);

        mvc.perform(post(MEMBERS + "/" + adminId + "/disable")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        mvc.perform(get(MEMBERS).with(panel()).cookie(admin)).andExpect(status().isForbidden());

        mvc.perform(post(MEMBERS + "/" + adminId + "/enable")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        // Re-enabled: the same session works again
        mvc.perform(get(MEMBERS).with(panel()).cookie(admin)).andExpect(status().isOk());
    }

    @Test
    void membersOfAnotherOrganizationAreNotFound() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        String agentId = addMember(owner, "AGENT", uniqueEmail());
        Cookie otherOwner = newOrganization(uniqueEmail());

        mvc.perform(post(MEMBERS + "/" + agentId + "/disable")
                        .with(panel())
                        .with(csrf())
                        .cookie(otherOwner))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Esa persona o invitación no existe."));
        mvc.perform(put(MEMBERS + "/" + agentId + "/role")
                        .with(panel())
                        .with(csrf())
                        .cookie(otherOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void temporaryPasswordOfAMemberOfAnotherOrganizationIsRejected() throws Exception {
        Cookie ownerA = newOrganization(uniqueEmail());
        String sharedEmail = uniqueEmail();
        addMember(ownerA, "AGENT", sharedEmail);
        activate(sharedEmail);

        Cookie ownerB = newOrganization(uniqueEmail());
        mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(ownerB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberBody("Otro Nombre", sharedEmail, "AGENT", TEMPORARY)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.existingUser").value(true));
        String sharedId = memberIdOf(ownerB, sharedEmail);

        mvc.perform(put(MEMBERS + "/" + sharedId + "/password")
                        .with(panel())
                        .with(csrf())
                        .cookie(ownerB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"otra-temporal-2\"}"))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(
                                        "Esta persona también pertenece a otras organizaciones; debe recuperar su contraseña con su correo."));
    }

    @Test
    void ownerSetsATemporaryPasswordOfAnAgentOfTheirOwnOrganization() throws Exception {
        String agentEmail = uniqueEmail();
        Cookie owner = newOrganization(uniqueEmail());
        String agentId = addMember(owner, "AGENT", agentEmail);
        activate(agentEmail);

        mvc.perform(put(MEMBERS + "/" + agentId + "/password")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"otra-temporal-2\"}"))
                .andExpect(status().isNoContent());

        assertThat(users.findByEmail(agentEmail).orElseThrow().mustChangePassword())
                .isTrue();
    }

    @Test
    void ownerReplacesTheAreasOfAnAgent() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        String agentId = addMember(owner, "AGENT", uniqueEmail());

        mvc.perform(put(MEMBERS + "/" + agentId + "/team-access")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"access\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamAccess").isEmpty());

        mvc.perform(put(MEMBERS + "/" + agentId + "/team-access")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"access\":[{\"teamId\":\"" + UUID.randomUUID() + "\",\"siteId\":null}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Revisa las áreas y sitios elegidos."));
    }

    @Test
    void invitationIsCreatedListedAndRevoked() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        String email = uniqueEmail();

        MvcResult created = mvc.perform(post(INVITATIONS)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"role\":\"AGENT\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitation.email").value(email))
                .andExpect(jsonPath("$.invitation.role").value("AGENT"))
                .andExpect(jsonPath("$.link").value(startsWith("https://app.localhost/invitacion#t=")))
                .andReturn();
        String invitationId = JsonPath.read(created.getResponse().getContentAsString(), "$.invitation.id");

        mvc.perform(get(INVITATIONS).with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email").value(hasItem(email)));

        mvc.perform(delete(INVITATIONS + "/" + invitationId)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner))
                .andExpect(status().isNoContent());

        MvcResult after = mvc.perform(get(INVITATIONS).with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(rows(after)).noneMatch(row -> email.equals(row.get("email")));
    }

    @Test
    void adminInvitesOnlyAgents() throws Exception {
        Cookie owner = newOrganization(uniqueEmail());
        Cookie admin = newMemberLogin(owner, "ADMIN", uniqueEmail());

        mvc.perform(post(INVITATIONS)
                        .with(panel())
                        .with(csrf())
                        .cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post(INVITATIONS)
                        .with(panel())
                        .with(csrf())
                        .cookie(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"role\":\"AGENT\"}"))
                .andExpect(status().isCreated());
    }

    /** A new organization whose owner is logged in: returns the owner's session. */
    private Cookie newOrganization(String ownerEmail) throws Exception {
        onboarding.create("Tienda " + uniqueSlug(), uniqueSlug(), new Owner("Dueña", ownerEmail, TEMPORARY));
        activate(ownerEmail);
        return login(ownerEmail);
    }

    /** Adds a member as the given session does, activates the account and logs it in. */
    private Cookie newMemberLogin(Cookie session, String role, String email) throws Exception {
        addMember(session, role, email);
        activate(email);
        return login(email);
    }

    /** Creates the member with a temporary password through the API; returns the member id. */
    private String addMember(Cookie session, String role, String email) throws Exception {
        MvcResult result = mvc.perform(post(MEMBERS)
                        .with(panel())
                        .with(csrf())
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberBody("Persona " + role.toLowerCase(), email, role, TEMPORARY)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.member.id");
    }

    /** Replaces the temporary password of a new account by a chosen one, as its own first change. */
    private void activate(String email) {
        UUID userId = users.findByEmail(email).orElseThrow().id();
        users.changePassword(userId, null, PASSWORD, null);
    }

    /** Logs in with the chosen password; the account belongs to one organization, so the session is READY. */
    private Cookie login(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/panel/session")
                        .with(panel())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("READY"))
                .andReturn();
        return result.getResponse().getCookie("SESSION");
    }

    private String memberIdOf(Cookie session, String email) throws Exception {
        MvcResult result = mvc.perform(get(MEMBERS).with(panel()).cookie(session))
                .andExpect(status().isOk())
                .andReturn();
        return rowWith(result, email).get("id").toString();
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

    private static String memberBody(String name, String email, String role, String password) {
        return "{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"role\":\"" + role + "\",\"password\":\""
                + password + "\"}";
    }

    private static RequestPostProcessor panel() {
        return request -> {
            request.setServerName(PANEL_HOST);
            return request;
        };
    }

    private static String uniqueSlug() {
        return "api-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String uniqueEmail() {
        return "persona-" + UUID.randomUUID() + "@relay.test";
    }
}
