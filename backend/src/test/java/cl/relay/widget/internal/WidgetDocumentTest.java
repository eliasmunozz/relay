package cl.relay.widget.internal;

import static cl.relay.support.ConversationFixtures.WIDGET_HOST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelSettings;
import cl.relay.structure.ChannelView;
import cl.relay.structure.FieldMode;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The iframe document of a channel ({@code /c/{publicKey}} on the widget host): framable only by the channel's
 * origins, with one policy and a nonce that matches the page. The page itself is a test stand-in
 * ({@code src/test/resources/static/widget/index.html}).
 */
@SpringBootTest
@AutoConfigureMockMvc
class WidgetDocumentTest {

    private static final Pattern NONCE = Pattern.compile("'nonce-([^']+)'");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private MemberAdministration administration;

    @Autowired
    private UserAccounts users;

    @Autowired
    private StructureAdministration structure;

    @Autowired
    private JdbcClient jdbc;

    private ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
    }

    @Test
    void anUnknownChannelHasNoDocument() throws Exception {
        mvc.perform(get("/c/pk_no_existe").with(widget())).andExpect(status().isNotFound());
    }

    @Test
    void theDocumentIsFramableOnlyByTheOriginsOfItsChannel() throws Exception {
        String key = channel(List.of("https://tienda.cl")).publicKey();

        MvcResult result = mvc.perform(get("/c/" + key).with(widget()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Frame-Options"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andReturn();

        List<String> policies = result.getResponse().getHeaders("Content-Security-Policy");
        assertThat(policies).as("one policy, not two").hasSize(1);
        String policy = policies.get(0);
        assertThat(policy).containsOnlyOnce("frame-ancestors");
        assertThat(policy).endsWith("frame-ancestors https://tienda.cl");

        String body = result.getResponse().getContentAsString();
        String nonce = nonceOf(policy);
        assertThat(body).contains("ngCspNonce=\"" + nonce + "\"").doesNotContain("__CSP_NONCE__");
    }

    @Test
    void aChannelWithoutOriginsIsFramableByNobody() throws Exception {
        String key = channel(List.of()).publicKey();

        mvc.perform(get("/c/" + key).with(widget()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Content-Security-Policy", not(containsString("https://tienda.cl"))));
    }

    @Test
    void everyDocumentGetsItsOwnNonce() throws Exception {
        String key = channel(List.of("https://tienda.cl")).publicKey();

        String first = nonceOf(policyOf(key));
        String second = nonceOf(policyOf(key));

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void onlyWellFormedOriginsReachTheHeader() {
        assertThat(WidgetDocumentController.frameAncestors(List.of("https://tienda.cl", "http://localhost:8080")))
                .isEqualTo("https://tienda.cl http://localhost:8080");
        assertThat(WidgetDocumentController.frameAncestors(List.of("https://x.cl; script-src *")))
                .isEqualTo("'none'");
        assertThat(WidgetDocumentController.frameAncestors(List.of(
                        "https://a.cl",
                        "javascript:alert(1)",
                        "https://b.cl/ruta",
                        "https://c.cl' 'unsafe-inline",
                        "https://d.cl\r\nX-Injected: 1")))
                .isEqualTo("https://a.cl");
        assertThat(WidgetDocumentController.frameAncestors(List.of())).isEqualTo("'none'");
    }

    private String policyOf(String key) throws Exception {
        return mvc.perform(get("/c/" + key).with(widget()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("Content-Security-Policy");
    }

    private static String nonceOf(String policy) {
        Matcher matcher = NONCE.matcher(policy);
        assertThat(matcher.find()).as("nonce in %s", policy).isTrue();
        return matcher.group(1);
    }

    /** A channel of a fresh organization whose allowed origins are the given ones (null is not sent: none). */
    private ChannelView channel(List<String> origins) {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID team = fixtures.team(organization, actor, company, "SAC");
        SiteView site = fixtures.site(organization, actor, company, "Centro");
        ChannelView channel = fixtures.channel(organization, actor, site.id(), List.of(team));
        return TenantContext.callAs(
                organization,
                () -> structure.updateChannel(
                        actor,
                        channel.id(),
                        new ChannelSettings(
                                "Chat de la tienda",
                                "Hola",
                                FieldMode.OPTIONAL,
                                FieldMode.OPTIONAL,
                                FieldMode.OPTIONAL,
                                origins,
                                true,
                                List.of(team))));
    }

    private static RequestPostProcessor widget() {
        return request -> {
            request.setServerName(WIDGET_HOST);
            return request;
        };
    }
}
