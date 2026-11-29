package cl.relay.web.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Host routing, CSP and the Angular apps served from the jar (index fixtures in src/test/resources/static). */
@SpringBootTest
@AutoConfigureMockMvc
class HostSecurityTest {

    private static final Pattern CSP_NONCE = Pattern.compile("script-src 'self' 'nonce-([A-Za-z0-9+/=]+)'");

    @Autowired
    MockMvc mvc;

    static RequestPostProcessor host(String name) {
        return request -> {
            request.setServerName(name);
            return request;
        };
    }

    @Test
    void panelRoutesGetIndexWithTheNonceOfTheirCsp() throws Exception {
        MvcResult result = mvc.perform(get("/bandeja/123").with(host("app.localhost")))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("panel fixture")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn();

        String csp = result.getResponse().getHeader("Content-Security-Policy");
        assertThat(csp).contains("frame-ancestors 'none'").contains("object-src 'none'");
        Matcher nonce = CSP_NONCE.matcher(csp);
        assertThat(nonce.find()).isTrue();
        assertThat(csp).contains("style-src 'self' 'nonce-" + nonce.group(1) + "'");
        assertThat(result.getResponse().getContentAsString())
                .contains("ngCspNonce=\"" + nonce.group(1) + "\"")
                .doesNotContain(SpaController.NONCE_PLACEHOLDER);
    }

    @Test
    void everyResponseGetsANewNonce() throws Exception {
        String first = mvc.perform(get("/").with(host("app.localhost")))
                .andReturn()
                .getResponse()
                .getHeader("Content-Security-Policy");
        String second = mvc.perform(get("/").with(host("app.localhost")))
                .andReturn()
                .getResponse()
                .getHeader("Content-Security-Policy");
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void hashedAssetsAreCachedForAYear() throws Exception {
        mvc.perform(get("/main-TESTHASH.js").with(host("app.localhost")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
    }

    @Test
    void missingAssetsAreNotFoundInsteadOfTheIndex() throws Exception {
        mvc.perform(get("/main-MISSING1.js").with(host("app.localhost"))).andExpect(status().isNotFound());
    }

    @Test
    void eachHostServesItsOwnApp() throws Exception {
        mvc.perform(get("/organizaciones").with(host("plataforma.localhost")))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("platform fixture")));
        // The panel's files are not reachable from the platform host
        mvc.perform(get("/main-TESTHASH.js").with(host("plataforma.localhost"))).andExpect(status().isNotFound());
    }

    @Test
    void apiPathsNeverFallBackToTheApp() throws Exception {
        mvc.perform(get("/api/panel/anything").with(host("app.localhost"))).andExpect(status().isUnauthorized());
        // Another host's API: anonymous gets 401 like any denied request (with a session it is 403, see
        // PlatformSessionApiTest)
        mvc.perform(get("/api/platform/organizations").with(host("app.localhost")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unlistedRequestsAreDenied() throws Exception {
        mvc.perform(post("/bandeja").with(host("app.localhost"))).andExpect(status().isForbidden()); // no CSRF token
        mvc.perform(post("/bandeja").with(host("app.localhost")).with(csrf())).andExpect(status().isUnauthorized());
        // The widget host serves its files and the iframe document, never an app shell; its API needs the token
        mvc.perform(get("/").with(host("widget.localhost"))).andExpect(status().isNotFound());
        mvc.perform(get("/index.html").with(host("widget.localhost"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/widget/conversations").with(host("widget.localhost")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/bandeja").with(host("widget.localhost"))).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownHostsOnlyGetTheHealthCheck() throws Exception {
        mvc.perform(get("/").with(host("relay.example.com"))).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/health").with(host("relay.example.com"))).andExpect(status().isOk());
    }
}
