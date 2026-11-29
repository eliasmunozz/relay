package cl.relay.panel.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.Actor;
import cl.relay.members.InvitationCreated;
import cl.relay.members.Invitations;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Password recovery and invitation links, which are public: the token is the only credential. */
@SpringBootTest
@AutoConfigureMockMvc
class PanelPublicLinksApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    OrganizationService organizations;

    @Autowired
    MemberAdministration administration;

    @Autowired
    Invitations invitations;

    @Autowired
    UserAccounts users;

    TestTeams teams;

    @BeforeEach
    void setUp() {
        teams = new TestTeams(organizations, administration, users);
    }

    @Test
    void recoveryAnswersTheSameWhetherTheEmailExistsOrNot() throws Exception {
        MemberView member = teams.member(teams.organization(), Role.AGENT);

        post(PanelSecurityConfig.PASSWORD_RESET, "{\"email\":\"" + member.email() + "\"}")
                .andExpect(status().isAccepted());
        post(PanelSecurityConfig.PASSWORD_RESET, "{\"email\":\"" + TestTeams.uniqueEmail("nadie") + "\"}")
                .andExpect(status().isAccepted());
    }

    @Test
    void recoveryLinkSetsANewPasswordOnce() throws Exception {
        MemberView member = teams.member(teams.organization(), Role.AGENT);
        String token = users.startPasswordReset(member.email()).orElseThrow().token();

        post(PanelSecurityConfig.PASSWORD_RESET_CONFIRM, "{\"token\":\"" + token + "\",\"newPassword\":\"corta\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").value("Usa entre 10 y 64 caracteres."));
        post(PanelSecurityConfig.PASSWORD_RESET_CONFIRM, confirm(token)).andExpect(status().isNoContent());
        post(PanelSecurityConfig.PASSWORD_RESET_CONFIRM, confirm(token))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.detail").value("El enlace venció o ya se usó."));

        assertThat(users.authenticate(member.email(), "recuperada-1234")).isPresent();
    }

    @Test
    void newPersonAcceptsAnInvitationOnce() throws Exception {
        UUID organization = teams.organization();
        String email = TestTeams.uniqueEmail("invitada");
        String token = invite(organization, email, Role.AGENT);

        post(PanelSecurityConfig.INVITATION_LOOKUP, "{\"token\":\"" + token + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("AGENT"))
                .andExpect(jsonPath("$.existingUser").value(false));
        post(PanelSecurityConfig.INVITATION_ACCEPT, "{\"token\":\"" + token + "\",\"password\":\"elegida-1234\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe tu nombre."));
        post(
                        PanelSecurityConfig.INVITATION_ACCEPT,
                        "{\"token\":\"" + token + "\",\"name\":\"Invitada\",\"password\":\"elegida-1234\"}")
                .andExpect(status().isNoContent());

        assertThat(users.authenticate(email, "elegida-1234"))
                .get()
                .satisfies(user -> assertThat(user.mustChangePassword()).isFalse());
        post(PanelSecurityConfig.INVITATION_LOOKUP, "{\"token\":\"" + token + "\"}")
                .andExpect(status().isGone());
    }

    @Test
    void existingAccountConfirmsWithItsPassword() throws Exception {
        MemberView elsewhere = teams.member(teams.organization(), Role.OWNER);
        UUID organization = teams.organization();
        String token = invite(organization, elsewhere.email(), Role.ADMIN);

        post(PanelSecurityConfig.INVITATION_LOOKUP, "{\"token\":\"" + token + "\"}")
                .andExpect(jsonPath("$.existingUser").value(true));
        post(PanelSecurityConfig.INVITATION_ACCEPT, "{\"token\":\"" + token + "\",\"password\":\"incorrecta-123\"}")
                .andExpect(status().isUnauthorized());
        post(
                        PanelSecurityConfig.INVITATION_ACCEPT,
                        "{\"token\":\"" + token + "\",\"password\":\"" + TestTeams.PASSWORD + "\"}")
                .andExpect(status().isNoContent());

        String role = TenantContext.callAs(
                organization,
                () -> administration.list(Actor.platform(organization)).stream()
                        .filter(member -> member.userId().equals(elsewhere.userId()))
                        .findFirst()
                        .orElseThrow()
                        .role()
                        .name());
        assertThat(role).isEqualTo("ADMIN");
    }

    @Test
    void unknownAndRevokedLinksAreGone() throws Exception {
        UUID organization = teams.organization();
        InvitationCreated created = TenantContext.callAs(
                organization,
                () -> invitations.invite(Actor.platform(organization), TestTeams.uniqueEmail("anulada"), Role.AGENT));
        TenantContext.callAs(organization, () -> {
            invitations.revoke(
                    Actor.platform(organization), created.invitation().id());
            return null;
        });

        post(PanelSecurityConfig.INVITATION_LOOKUP, "{\"token\":\"" + tokenOf(created) + "\"}")
                .andExpect(status().isGone());
        post(PanelSecurityConfig.INVITATION_LOOKUP, "{\"token\":\"no-existe\"}").andExpect(status().isGone());
    }

    @Test
    void linksOfASuspendedOrganizationDoNotWork() throws Exception {
        UUID organization = teams.organization();
        String token = invite(organization, TestTeams.uniqueEmail("suspendida"), Role.AGENT);

        organizations.suspend(organization);

        post(PanelSecurityConfig.INVITATION_LOOKUP, "{\"token\":\"" + token + "\"}")
                .andExpect(status().isGone());
    }

    private String invite(UUID organization, String email, Role role) {
        InvitationCreated created =
                TenantContext.callAs(organization, () -> invitations.invite(Actor.platform(organization), email, role));
        assertThat(created.link()).startsWith("https://app.localhost/invitacion#t=");
        return tokenOf(created);
    }

    private static String tokenOf(InvitationCreated created) {
        return created.link().substring(created.link().indexOf("#t=") + 3);
    }

    private static String confirm(String token) {
        return "{\"token\":\"" + token + "\",\"newPassword\":\"recuperada-1234\"}";
    }

    private ResultActions post(String path, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(path)
                .with(request -> {
                    request.setServerName("app.localhost");
                    return request;
                })
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
