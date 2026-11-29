package cl.relay.panel.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.ai.AiService;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.ConversationRows;
import cl.relay.support.ConversationRows.Scene;
import cl.relay.support.FakeAiClient;
import cl.relay.support.TestTeams;
import cl.relay.users.UserAccounts;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** The assistant of a site in the panel: owners and admins only; an agent gets 403 on every endpoint. */
@SpringBootTest
@AutoConfigureMockMvc
class PanelAssistantApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    OrganizationService organizations;

    @Autowired
    MemberAdministration administration;

    @Autowired
    UserAccounts users;

    @Autowired
    StructureAdministration structure;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AiService ai;

    @Autowired
    FakeAiClient client;

    ConversationFixtures fixtures;
    Scene scene;
    String base;

    @BeforeEach
    void setUp() {
        client.reset();
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
        scene = new ConversationRows(fixtures, jdbc).scene();
        base = "/api/panel/sites/" + scene.site() + "/assistant";
    }

    @Test
    void theOwnerSeesTheDefaultsAndAnAgentGetsForbidden() throws Exception {
        Cookie owner = login(scene.owner());
        Cookie agent = login(fixtures.member(scene.organization(), Role.AGENT));

        mvc.perform(get(base).with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteId").value(scene.site().toString()))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.name").value("relAI"))
                .andExpect(jsonPath("$.teamIds.length()").value(0))
                .andExpect(jsonPath("$.mode").value("NO_AGENTS"))
                .andExpect(jsonPath("$.maxReplies").value(8))
                .andExpect(jsonPath("$.aiAvailable").value(false))
                .andExpect(jsonPath("$.aiReason").value("DISABLED"));
        mvc.perform(get(base).with(panel()).cookie(agent)).andExpect(status().isForbidden());
        mvc.perform(put(base)
                        .with(panel())
                        .with(csrf())
                        .cookie(agent)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(form(false, "Sofía", "", List.of(), "ALWAYS", 3)))
                .andExpect(status().isForbidden());
        mvc.perform(post(base + "/test")
                        .with(panel())
                        .with(csrf())
                        .cookie(agent)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(testForm("¿Hola?")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/panel/sites/" + UUID.randomUUID() + "/assistant")
                        .with(panel())
                        .cookie(owner))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Ese sitio no existe."));
    }

    @Test
    void theOwnerSavesTheAssistantAndTheFormIsChecked() throws Exception {
        Cookie owner = login(scene.owner());
        UUID otherOrganizationsTeam =
                new ConversationRows(fixtures, jdbc).scene().team();

        mvc.perform(put(base)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(form(true, "", "", List.of(), "ALWAYS", 3)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."))
                .andExpect(jsonPath("$.errors.enabled").value("Escribe las instrucciones antes de activarlo."));
        mvc.perform(put(base)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                form(false, "Sofía", "Atiendes envíos.", List.of(otherOrganizationsTeam), "ALWAYS", 3)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.teamIds").value("Elige áreas de este sitio."));
        mvc.perform(put(base)
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(form(true, "Sofía", "Atiendes envíos.", List.of(scene.team()), "OUTSIDE_HOURS", 5)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.name").value("Sofía"))
                .andExpect(jsonPath("$.teamIds[0]").value(scene.team().toString()))
                .andExpect(jsonPath("$.mode").value("OUTSIDE_HOURS"))
                .andExpect(jsonPath("$.maxReplies").value(5))
                .andExpect(jsonPath("$.aiReason").value("DISABLED"));
        mvc.perform(get(base).with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Sofía"))
                .andExpect(jsonPath("$.instructions").value("Atiendes envíos."));
    }

    @Test
    void theTestRunsTheUnsavedFormWithTheModelWhenAiIsOn() throws Exception {
        Cookie owner = login(scene.owner());

        mvc.perform(post(base + "/test")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(testForm("¿Envían a Arica?")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("La IA no está activada para tu organización. Pídela al equipo de Relay."));

        ai.configure(scene.organization(), true, 100_000);
        client.answerText("Sí, a todo Chile.");
        mvc.perform(post(base + "/test")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(testForm("¿Envían a Arica?")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Sí, a todo Chile."))
                .andExpect(jsonPath("$.handoff").isEmpty());

        mvc.perform(post(base + "/test")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Sofía", "instructions": "", "knowledge": "",
                                 "messages": [{"role": "AI", "text": "Hola"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.messages").value("Escribe un mensaje de prueba."));

        client.fail();
        mvc.perform(post(base + "/test")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(testForm("¿Envían a Arica?")))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail")
                        .value("La IA no respondió como esperábamos. Inténtalo de nuevo en unos minutos."));
    }

    /** The settings form as the panel sends it. */
    private static String form(
            boolean enabled, String name, String instructions, List<UUID> teamIds, String mode, int maxReplies) {
        String teams = teamIds.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(", "));
        return """
                {"enabled": %s, "name": "%s", "instructions": "%s", "knowledge": "",
                 "teamIds": [%s], "mode": "%s", "maxReplies": %d}
                """.formatted(enabled, name, instructions, teams, mode, maxReplies);
    }

    /** The unsaved form with a one-message conversation from the visitor. */
    private static String testForm(String visitorText) {
        return """
                {"name": "Sofía", "instructions": "Atiendes envíos.", "knowledge": "",
                 "messages": [{"role": "CONTACT", "text": "%s"}]}
                """.formatted(visitorText);
    }

    private static RequestPostProcessor panel() {
        return request -> {
            request.setServerName(PANEL_HOST);
            return request;
        };
    }

    private Cookie login(MemberView member) throws Exception {
        return mvc.perform(post("/api/panel/session")
                        .with(panel())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("email", member.email(), "password", TestTeams.PASSWORD)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }
}
