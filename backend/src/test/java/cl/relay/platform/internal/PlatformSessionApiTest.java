package cl.relay.platform.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(
        properties = {
            "relay.platform.bootstrap-admin.email=Root@Relay.Test",
            "relay.platform.bootstrap-admin.password=correct-horse-battery"
        })
@AutoConfigureMockMvc
class PlatformSessionApiTest {

    private static final String LOGIN = "{\"email\":\"root@relay.test\",\"password\":\"correct-horse-battery\"}";

    @Autowired
    MockMvc mvc;

    @Autowired
    PlatformAdminRepository admins;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void lockableAdmin() {
        if (admins.findByEmail("locked@relay.test").isEmpty()) {
            admins.save(new PlatformAdmin("locked@relay.test", passwordEncoder.encode("correct-horse-battery")));
        }
    }

    static RequestPostProcessor platform() {
        return host("plataforma.localhost");
    }

    static RequestPostProcessor host(String name) {
        return request -> {
            request.setServerName(name);
            return request;
        };
    }

    @Test
    void anonymousSessionIs401AndStillGetsTheCsrfCookie() throws Exception {
        mvc.perform(get(PlatformSessionController.PATH).with(platform()))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false));
    }

    @Test
    void loginRequiresCsrf() throws Exception {
        mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN))
                .andExpect(status().isForbidden());
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSame401() throws Exception {
        mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"root@relay.test\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@relay.test\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginOpensAServerSessionUntilLogout() throws Exception {
        MvcResult login = mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("root@relay.test"))
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andReturn();
        Cookie session = login.getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        assertThat(login.getResponse().getHeaders("Set-Cookie"))
                .as("session cookie attributes")
                .anySatisfy(header -> assertThat(header)
                        .startsWith("SESSION=")
                        .contains("; HttpOnly")
                        .contains("; Secure")
                        .contains("; SameSite=Strict")
                        .doesNotContain("Domain="));

        mvc.perform(get(PlatformSessionController.PATH).with(platform()).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("root@relay.test"));

        mvc.perform(delete(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .cookie(session))
                .andExpect(status().isNoContent());
        mvc.perform(get(PlatformSessionController.PATH).with(platform()).cookie(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void fiveFailuresLockThePlatformAdmin() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post(PlatformSessionController.PATH)
                    .with(platform())
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"locked@relay.test\",\"password\":\"wrong-password\"}"));
        }
        mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"locked@relay.test\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isUnauthorized());
        // The bootstrap admin, created from the same password, is not affected by another account's lock
        mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN))
                .andExpect(status().isOk());
    }

    @Test
    void platformSessionIsUselessOnOtherHosts() throws Exception {
        Cookie session = mvc.perform(post(PlatformSessionController.PATH)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN))
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        mvc.perform(get("/api/platform/organizations")
                        .with(host("app.localhost"))
                        .cookie(session))
                .andExpect(status().isForbidden());
    }
}
