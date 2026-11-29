package cl.relay.panel.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberStatus;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Panel login in steps, the membership read on every request, and session revocation. */
@SpringBootTest
@AutoConfigureMockMvc
class PanelSessionApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    OrganizationService organizations;

    @Autowired
    MemberAdministration administration;

    @Autowired
    UserAccounts users;

    TestTeams teams;

    @BeforeEach
    void setUp() {
        teams = new TestTeams(organizations, administration, users);
    }

    @Test
    void anonymousHasNoSession() throws Exception {
        perform(get(PanelSecurityConfig.SESSION)).andExpect(status().isUnauthorized());
        perform(get("/api/panel/members")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordUnknownEmailAndLockedAccountGetTheSame401() throws Exception {
        MemberView member = teams.member(teams.organization(), Role.AGENT);

        login(member.email(), "incorrecta").andExpect(status().isUnauthorized());
        login(TestTeams.uniqueEmail("nadie"), "incorrecta").andExpect(status().isUnauthorized());
        for (int i = 0; i < 5; i++) {
            login(member.email(), "incorrecta");
        }
        login(member.email(), TestTeams.PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void singleOrganizationIsChosenAtLogin() throws Exception {
        UUID organization = teams.organization();
        MemberView owner = teams.member(organization, Role.OWNER);

        Cookie session = sessionOf(login(owner.email(), TestTeams.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("READY"))
                .andExpect(jsonPath("$.user.email").value(owner.email()))
                .andExpect(jsonPath("$.current.organizationId").value(organization.toString()))
                .andExpect(jsonPath("$.current.role").value("OWNER")));

        perform(get(PanelSecurityConfig.SESSION).cookie(session))
                .andExpect(jsonPath("$.step").value("READY"))
                .andExpect(jsonPath("$.current.memberId").value(owner.id().toString()));
    }

    @Test
    void temporaryPasswordOnlyAllowsChangingIt() throws Exception {
        UUID organization = teams.organization();
        MemberView admin = teams.temporaryMember(organization, Role.ADMIN);

        Cookie session = sessionOf(login(admin.email(), TestTeams.TEMPORARY_PASSWORD)
                .andExpect(jsonPath("$.step").value("CHANGE_PASSWORD"))
                .andExpect(jsonPath("$.organizations").isEmpty()));

        perform(get("/api/panel/members").cookie(session)).andExpect(status().isForbidden());
        perform(put(PanelSecurityConfig.SESSION_ORGANIZATION)
                        .cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationId\":\"" + organization + "\"}"))
                .andExpect(status().isForbidden());

        Cookie changed = sessionOf(changePassword(session, "{\"newPassword\":\"elegida-por-mi\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("READY"))
                .andExpect(jsonPath("$.current.role").value("ADMIN")));

        perform(get(PanelSecurityConfig.SESSION).cookie(changed))
                .andExpect(jsonPath("$.step").value("READY"));
        // The session id changed when it moved up a step
        perform(get(PanelSecurityConfig.SESSION).cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void severalOrganizationsAreChosenExplicitly() throws Exception {
        UUID first = teams.organization();
        UUID second = teams.organization();
        UUID foreign = teams.organization();
        MemberView member = teams.member(first, Role.AGENT);
        teams.addMember(second, member.email(), Role.ADMIN);

        Cookie session = sessionOf(login(member.email(), TestTeams.PASSWORD)
                .andExpect(jsonPath("$.step").value("CHOOSE_ORGANIZATION"))
                .andExpect(jsonPath("$.organizations.length()").value(2))
                .andExpect(jsonPath("$.current").doesNotExist()));
        perform(get("/api/panel/members").cookie(session)).andExpect(status().isForbidden());

        choose(session, foreign).andExpect(status().isForbidden());
        choose(session, second)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("READY"))
                .andExpect(jsonPath("$.current.role").value("ADMIN"));

        perform(get(PanelSecurityConfig.SESSION).cookie(session))
                .andExpect(jsonPath("$.current.organizationId").value(second.toString()));
    }

    @Test
    void disabledMemberLosesAccessOnTheNextRequest() throws Exception {
        UUID organization = teams.organization();
        MemberView agent = teams.member(organization, Role.AGENT);
        Cookie session = sessionOf(login(agent.email(), TestTeams.PASSWORD));

        TenantContext.callAs(
                organization,
                () -> administration.changeStatus(Actor.platform(organization), agent.id(), MemberStatus.DISABLED));

        perform(get(PanelSecurityConfig.SESSION).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("NO_ORGANIZATION"))
                .andExpect(jsonPath("$.current").doesNotExist());
    }

    @Test
    void suspendedOrganizationIsLeftOut() throws Exception {
        UUID organization = teams.organization();
        MemberView owner = teams.member(organization, Role.OWNER);
        Cookie session = sessionOf(login(owner.email(), TestTeams.PASSWORD));

        organizations.suspend(organization);

        perform(get(PanelSecurityConfig.SESSION).cookie(session))
                .andExpect(jsonPath("$.step").value("NO_ORGANIZATION"));
        perform(get("/api/panel/members").cookie(session)).andExpect(status().isForbidden());
    }

    @Test
    void changingThePasswordClosesTheOtherSessions() throws Exception {
        MemberView owner = teams.member(teams.organization(), Role.OWNER);
        Cookie laptop = sessionOf(login(owner.email(), TestTeams.PASSWORD));
        Cookie phone = sessionOf(login(owner.email(), TestTeams.PASSWORD));

        changePassword(
                        laptop,
                        "{\"currentPassword\":\"" + TestTeams.PASSWORD + "\",\"newPassword\":\"nueva-clave-123\"}")
                .andExpect(status().isOk());

        perform(get(PanelSecurityConfig.SESSION).cookie(laptop)).andExpect(status().isOk());
        perform(get(PanelSecurityConfig.SESSION).cookie(phone)).andExpect(status().isUnauthorized());
    }

    @Test
    void temporaryPasswordFromAnAdminClosesEverySession() throws Exception {
        UUID organization = teams.organization();
        MemberView agent = teams.member(organization, Role.AGENT);
        Cookie session = sessionOf(login(agent.email(), TestTeams.PASSWORD));

        TenantContext.callAs(organization, () -> {
            administration.setTemporaryPassword(Actor.platform(organization), agent.id(), "asignada-por-admin");
            return null;
        });

        perform(get(PanelSecurityConfig.SESSION).cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongCurrentPasswordIsAFieldError() throws Exception {
        MemberView owner = teams.member(teams.organization(), Role.OWNER);
        Cookie session = sessionOf(login(owner.email(), TestTeams.PASSWORD));

        changePassword(session, "{\"currentPassword\":\"incorrecta\",\"newPassword\":\"nueva-clave-123\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currentPassword").value("La contraseña actual no es correcta."));
        // Not a temporary password: the current one is required
        changePassword(session, "{\"newPassword\":\"nueva-clave-123\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currentPassword").exists());
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        MemberView owner = teams.member(teams.organization(), Role.OWNER);
        Cookie session = sessionOf(login(owner.email(), TestTeams.PASSWORD));

        perform(delete(PanelSecurityConfig.SESSION).cookie(session)).andExpect(status().isNoContent());

        perform(get(PanelSecurityConfig.SESSION).cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void panelSessionIsUselessOnThePlatformHost() throws Exception {
        MemberView owner = teams.member(teams.organization(), Role.OWNER);
        Cookie session = sessionOf(login(owner.email(), TestTeams.PASSWORD));

        mvc.perform(get("/api/platform/organizations").cookie(session).with(request -> {
                    request.setServerName("plataforma.localhost");
                    return request;
                }))
                .andExpect(status().isForbidden());
    }

    @Test
    void loginRequiresCsrf() throws Exception {
        mvc.perform(post(PanelSecurityConfig.SESSION)
                        .with(PanelSessionApiTest::onPanel)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@relay.test\",\"password\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    private ResultActions login(String email, String password) throws Exception {
        return perform(post(PanelSecurityConfig.SESSION)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private ResultActions choose(Cookie session, UUID organization) throws Exception {
        return perform(put(PanelSecurityConfig.SESSION_ORGANIZATION)
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationId\":\"" + organization + "\"}"));
    }

    private ResultActions changePassword(Cookie session, String body) throws Exception {
        return perform(put(PanelSecurityConfig.MY_PASSWORD)
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        // The host first: csrf() looks up the token repository of the chain that matches the request
        return mvc.perform(request.with(PanelSessionApiTest::onPanel).with(csrf()));
    }

    private static MockHttpServletRequest onPanel(MockHttpServletRequest request) {
        request.setServerName("app.localhost");
        return request;
    }

    private static Cookie sessionOf(ResultActions result) {
        Cookie session = result.andReturn().getResponse().getCookie("SESSION");
        assertThat(session).as("SESSION cookie").isNotNull();
        return session;
    }
}
