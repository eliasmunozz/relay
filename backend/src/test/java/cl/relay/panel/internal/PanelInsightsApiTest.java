package cl.relay.panel.internal;

import static cl.relay.support.ConversationFixtures.PANEL_HOST;
import static cl.relay.support.ConversationFixtures.json;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.ai.AiService;
import cl.relay.insights.ConversationAnalyzer;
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
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Categories and on-demand analysis: owners and admins only; an agent gets 403. */
@SpringBootTest
@AutoConfigureMockMvc
class PanelInsightsApiTest {

    private static final String BASE = "/api/panel/insights";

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
    ConversationRows rows;
    Scene scene;

    @BeforeEach
    void setUp() {
        client.reset();
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
        rows = new ConversationRows(fixtures, jdbc);
        scene = rows.scene();
    }

    @Test
    void theOwnerManagesCategoriesAndAnAgentCannot() throws Exception {
        Cookie owner = login(scene.owner());
        Cookie agent = login(fixtures.member(scene.organization(), Role.AGENT));

        mvc.perform(get(BASE + "/categories").with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[6].name").value("Otro"));
        mvc.perform(post(BASE + "/categories")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("name", "", "description", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."));
        mvc.perform(post(BASE + "/categories")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("name", "Mayoristas", "description", "Compras por volumen.")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Mayoristas"));
        mvc.perform(get(BASE + "/categories").with(panel()).cookie(agent)).andExpect(status().isForbidden());
    }

    @Test
    void analyzesOnDemandOnlyWhenAiIsAvailable() throws Exception {
        Cookie owner = login(scene.owner());
        rows.conversation(scene, "CLOSED", "C:¿Hacen envíos a Arica?", "M:Sí, en 5 días");

        mvc.perform(get(BASE + "/status").with(panel()).cookie(owner))
                .andExpect(jsonPath("$.aiAvailable").value(false))
                .andExpect(jsonPath("$.aiReason").value("DISABLED"))
                .andExpect(jsonPath("$.pending").value(1));
        mvc.perform(post(BASE + "/analyze").with(panel()).with(csrf()).cookie(owner))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("La IA no está activada para tu organización. Pídela al equipo de Relay."));

        ai.configure(scene.organization(), true, 100_000);
        client.answerTool(
                ConversationAnalyzer.TOOL,
                Map.of(
                        "category", "Despacho y seguimiento",
                        "topic", "Envío a regiones",
                        "kind", "QUESTION",
                        "sentiment", "POSITIVE",
                        "resolved", true,
                        "products", List.of(),
                        "summary", "Consultó por envíos a Arica y se le confirmó el plazo."));
        mvc.perform(post(BASE + "/analyze").with(panel()).with(csrf()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzed").value(1))
                .andExpect(jsonPath("$.pending").value(0));
    }

    @Test
    void reportsNeedAnalyzedConversationsAndAreNotForAgents() throws Exception {
        Cookie owner = login(scene.owner());
        Cookie agent = login(fixtures.member(scene.organization(), Role.AGENT));
        rows.conversation(scene, "CLOSED", "C:Hola", "M:Hola");
        ai.configure(scene.organization(), true, 100_000);

        mvc.perform(get(BASE + "/summary").with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversations").value(1))
                .andExpect(jsonPath("$.analyzed").value(0))
                .andExpect(jsonPath("$.sentiment.length()").value(3));
        mvc.perform(get(BASE + "/summary?from=2026-02-01&to=2026-01-01")
                        .with(panel())
                        .cookie(owner))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La fecha final no puede ser anterior a la inicial."));
        mvc.perform(post(BASE + "/reports")
                        .with(panel())
                        .with(csrf())
                        .cookie(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Aún no hay conversaciones analizadas en este periodo."));
        mvc.perform(get(BASE + "/reports").with(panel()).cookie(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(BASE + "/summary").with(panel()).cookie(agent)).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/reports")
                        .with(panel())
                        .with(csrf())
                        .cookie(agent)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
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
