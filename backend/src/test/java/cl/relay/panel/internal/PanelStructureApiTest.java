package cl.relay.panel.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.support.TestTeams;
import cl.relay.users.UserAccounts;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** The structure API of the panel, through real logins: owners manage it, agents only read their part of it. */
@SpringBootTest
@AutoConfigureMockMvc
class PanelStructureApiTest {

    private static final String PANEL_HOST = "app.localhost";
    private static final String STRUCTURE = "/api/panel/structure";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private MemberAdministration administration;

    @Autowired
    private UserAccounts users;

    private TestTeams teams;

    @BeforeEach
    void setUp() {
        teams = new TestTeams(organizations, administration, users);
    }

    @Test
    void ownerBuildsTheStructureAndItsChannelOverHttp() throws Exception {
        Cookie owner = ownerSession();

        getWith(owner, STRUCTURE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companies.length()").value(1))
                .andExpect(jsonPath("$.companies[0].sites").isEmpty());

        ResultActions created = postWith(owner, "/api/panel/companies", "{\"name\":\"Segunda\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Segunda"));
        String company = id(created);
        putWith(owner, "/api/panel/companies/" + company, "{\"name\":\"Renombrada\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renombrada"));

        String site = id(postWith(
                        owner,
                        "/api/panel/companies/" + company + "/sites",
                        "{\"name\":\"Centro\",\"url\":\"https://centro.cl/tienda\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channel").isEmpty()));
        putWith(owner, "/api/panel/sites/" + site, "{\"name\":\"Centro\",\"url\":\"https://centro.cl\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://centro.cl"));

        String team = id(postWith(owner, "/api/panel/companies/" + company + "/teams", "{\"name\":\"SAC\"}")
                .andExpect(status().isCreated()));
        putWith(owner, "/api/panel/teams/" + team, "{\"name\":\"Atención\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Atención"));

        MvcResult channelCreated = postWith(owner, "/api/panel/sites/" + site + "/channel", "{}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Centro"))
                .andExpect(jsonPath("$.allowedOrigins[0]").value("https://centro.cl"))
                .andExpect(jsonPath("$.snippet").value(containsString("https://widget.localhost/widget.js")))
                .andReturn();
        String channel = JsonPath.read(channelCreated.getResponse().getContentAsString(), "$.id");
        String firstKey = JsonPath.read(channelCreated.getResponse().getContentAsString(), "$.publicKey");

        getWith(owner, "/api/panel/channels/" + channel)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamIds").isEmpty());
        putWith(owner, "/api/panel/channels/" + channel, """
                        {"name":"Chat Centro","welcomeMessage":"Hola de nuevo","nameField":"REQUIRED",
                         "emailField":"REQUIRED","rutField":"HIDDEN",
                         "allowedOrigins":["https://centro.cl","http://localhost:8080"],
                         "enabled":false,"teamIds":["%s"]}
                        """.formatted(team))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamIds[0]").value(team))
                .andExpect(jsonPath("$.rutField").value("HIDDEN"))
                .andExpect(jsonPath("$.enabled").value(false));

        // Read back from the database, not from the entity that was just saved
        getWith(owner, "/api/panel/channels/" + channel)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowedOrigins[1]").value("http://localhost:8080"))
                .andExpect(jsonPath("$.teamIds[0]").value(team))
                .andExpect(jsonPath("$.enabled").value(false));

        MvcResult rotated = postWith(owner, "/api/panel/channels/" + channel + "/rotate-key", "{}")
                .andExpect(status().isOk())
                .andReturn();
        String secondKey = JsonPath.read(rotated.getResponse().getContentAsString(), "$.publicKey");
        assertThat(secondKey).isNotEqualTo(firstKey);

        String structureNow = getWith(owner, STRUCTURE)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<Object> enabled =
                JsonPath.read(structureNow, "$.companies[?(@.id == '" + company + "')].sites[0].channel.enabled");
        assertThat(enabled).containsExactly(false);

        deleteWith(owner, "/api/panel/channels/" + channel).andExpect(status().isNoContent());
        getWith(owner, "/api/panel/channels/" + channel).andExpect(status().isNotFound());
        deleteWith(owner, "/api/panel/sites/" + site).andExpect(status().isNoContent());
        deleteWith(owner, "/api/panel/teams/" + team).andExpect(status().isNoContent());
        deleteWith(owner, "/api/panel/companies/" + company).andExpect(status().isNoContent());
    }

    @Test
    void invalidFieldsAreReportedTogether() throws Exception {
        Cookie owner = ownerSession();
        String company = firstCompany(owner);
        String site = id(postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Centro\"}"));
        String channel = id(postWith(owner, "/api/panel/sites/" + site + "/channel", "{}"));

        postWith(owner, "/api/panel/companies", "{\"name\":\"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."));
        postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Norte\",\"url\":\"tienda.cl\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.url").value("Escribe la dirección completa, como https://tienda.cl."));
        putWith(owner, "/api/panel/channels/" + channel, """
                        {"name":"","welcomeMessage":"","nameField":"OPTIONAL","emailField":"REQUIRED",
                         "rutField":"OPTIONAL","allowedOrigins":["tienda.cl/productos"],"enabled":true,"teamIds":[]}
                        """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Escribe el nombre."))
                .andExpect(jsonPath("$.errors.welcomeMessage").value("Escribe el mensaje de bienvenida."))
                .andExpect(jsonPath("$.errors.allowedOrigins")
                        .value("Usa direcciones como https://tienda.cl, sin rutas."));
    }

    @Test
    void agentReadsItsPartAndCannotChangeAnything() throws Exception {
        Cookie owner = ownerSession();
        String company = firstCompany(owner);
        String site = id(postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Centro\"}"));
        String sac = id(postWith(owner, "/api/panel/companies/" + company + "/teams", "{\"name\":\"SAC\"}"));
        String ventas = id(postWith(owner, "/api/panel/companies/" + company + "/teams", "{\"name\":\"Ventas\"}"));
        String channel = id(postWith(owner, "/api/panel/sites/" + site + "/channel", "{}"));

        MemberView agent = teams.member(organizationOf(owner), Role.AGENT);
        putWith(
                        owner,
                        "/api/panel/members/" + agent.id() + "/team-access",
                        "{\"access\":[{\"teamId\":\"" + sac + "\",\"siteId\":null}]}")
                .andExpect(status().isOk());
        Cookie agentSession = login(agent.email());

        getWith(agentSession, STRUCTURE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companies.length()").value(1))
                .andExpect(jsonPath("$.companies[0].teams.length()").value(1))
                .andExpect(jsonPath("$.companies[0].teams[0].id").value(sac))
                .andExpect(jsonPath("$.companies[0].sites[0].id").value(site))
                .andExpect(jsonPath("$.companies[0].sites[0].channel").isEmpty());

        postWith(agentSession, "/api/panel/companies", "{\"name\":\"Intrusa\"}").andExpect(status().isForbidden());
        postWith(agentSession, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Otro\"}")
                .andExpect(status().isForbidden());
        putWith(agentSession, "/api/panel/teams/" + ventas, "{\"name\":\"Robada\"}")
                .andExpect(status().isForbidden());
        postWith(agentSession, "/api/panel/sites/" + site + "/channel", "{}").andExpect(status().isForbidden());
        getWith(agentSession, "/api/panel/channels/" + channel).andExpect(status().isForbidden());
        deleteWith(agentSession, "/api/panel/sites/" + site).andExpect(status().isForbidden());
    }

    @Test
    void idsOfAnotherOrganizationAreNotFound() throws Exception {
        Cookie owner = ownerSession();
        String company = firstCompany(owner);
        String site = id(postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Centro\"}"));
        String team = id(postWith(owner, "/api/panel/companies/" + company + "/teams", "{\"name\":\"SAC\"}"));
        String channel = id(postWith(owner, "/api/panel/sites/" + site + "/channel", "{}"));

        Cookie other = ownerSession();
        getWith(other, "/api/panel/channels/" + channel)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No existe."));
        putWith(other, "/api/panel/sites/" + site, "{\"name\":\"Robado\"}").andExpect(status().isNotFound());
        deleteWith(other, "/api/panel/teams/" + team).andExpect(status().isNotFound());
        postWith(other, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Ajeno\"}")
                .andExpect(status().isNotFound());
        postWith(other, "/api/panel/sites/" + site + "/channel", "{}").andExpect(status().isNotFound());
    }

    @Test
    void namesAndRulesConflictWith409() throws Exception {
        Cookie owner = ownerSession();
        String company = firstCompany(owner);
        String site = id(postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Centro\"}"));
        postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"centro\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe un sitio con ese nombre en la empresa."));
        postWith(owner, "/api/panel/companies/" + company + "/teams", "{\"name\":\"SAC\"}")
                .andExpect(status().isCreated());
        postWith(owner, "/api/panel/companies/" + company + "/teams", "{\"name\":\"sac\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe un área con ese nombre en la empresa."));
        postWith(owner, "/api/panel/sites/" + site + "/channel", "{}").andExpect(status().isCreated());
        postWith(owner, "/api/panel/sites/" + site + "/channel", "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Este sitio ya tiene un canal."));
        deleteWith(owner, "/api/panel/companies/" + company)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("No puedes eliminar la única empresa."));
    }

    @Test
    void channelOffersOnlyAreasOfItsCompany() throws Exception {
        Cookie owner = ownerSession();
        String company = firstCompany(owner);
        String site = id(postWith(owner, "/api/panel/companies/" + company + "/sites", "{\"name\":\"Centro\"}"));
        String channel = id(postWith(owner, "/api/panel/sites/" + site + "/channel", "{}"));
        String otherCompany = id(postWith(owner, "/api/panel/companies", "{\"name\":\"Otra\"}"));
        String theirTeam =
                id(postWith(owner, "/api/panel/companies/" + otherCompany + "/teams", "{\"name\":\"Ventas\"}"));

        putWith(owner, "/api/panel/channels/" + channel, """
                        {"name":"Chat","welcomeMessage":"Hola","nameField":"OPTIONAL","emailField":"REQUIRED",
                         "rutField":"OPTIONAL","allowedOrigins":[],"enabled":true,"teamIds":["%s"]}
                        """.formatted(theirTeam))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.teamIds").value("Elige áreas de la misma empresa."));
    }

    private Cookie ownerSession() throws Exception {
        UUID organization = teams.organization();
        MemberView owner = teams.member(organization, Role.OWNER);
        return login(owner.email());
    }

    private UUID organizationOf(Cookie session) throws Exception {
        MvcResult result = getWith(session, "/api/panel/session")
                .andExpect(status().isOk())
                .andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.current.organizationId"));
    }

    private String firstCompany(Cookie session) throws Exception {
        MvcResult result =
                getWith(session, STRUCTURE).andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.companies[0].id");
    }

    /** Logs in with the password the test teams use; the account belongs to one organization, so it is READY. */
    private Cookie login(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/panel/session")
                        .with(panel())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + TestTeams.PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("READY"))
                .andReturn();
        return result.getResponse().getCookie("SESSION");
    }

    private ResultActions getWith(Cookie session, String url) throws Exception {
        return mvc.perform(get(url).with(panel()).cookie(session));
    }

    private ResultActions postWith(Cookie session, String url, String body) throws Exception {
        return mvc.perform(post(url)
                .with(panel())
                .with(csrf())
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions putWith(Cookie session, String url, String body) throws Exception {
        return mvc.perform(put(url).with(panel())
                .with(csrf())
                .cookie(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions deleteWith(Cookie session, String url) throws Exception {
        return mvc.perform(delete(url).with(panel()).with(csrf()).cookie(session));
    }

    /** The id of the created item in a response. */
    private static String id(ResultActions result) throws Exception {
        MvcResult done = result.andReturn();
        return JsonPath.read(done.getResponse().getContentAsString(), "$.id");
    }

    private static RequestPostProcessor panel() {
        return request -> {
            request.setServerName(PANEL_HOST);
            return request;
        };
    }
}
