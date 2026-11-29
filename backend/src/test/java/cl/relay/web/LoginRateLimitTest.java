package cl.relay.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "relay.security.login-rate-limit-per-minute=3")
@AutoConfigureMockMvc
class LoginRateLimitTest {

    @Autowired
    MockMvc mvc;

    @Test
    void panelLoginAndRecoveryShareThePerIpLimit() throws Exception {
        attempt("app.localhost", "/api/panel/session", "10.0.0.1").andExpect(status().isUnauthorized());
        attempt("app.localhost", "/api/panel/session", "10.0.0.1").andExpect(status().isUnauthorized());
        attempt("app.localhost", "/api/panel/password-reset", "10.0.0.1").andExpect(status().isAccepted());

        attempt("app.localhost", "/api/panel/session", "10.0.0.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Demasiados intentos. Espera un minuto y vuelve a intentarlo."));
        attempt("app.localhost", "/api/panel/session", "10.0.0.2").andExpect(status().isUnauthorized());
    }

    @Test
    void platformLoginIsLimitedToo() throws Exception {
        for (int i = 0; i < 3; i++) {
            attempt("plataforma.localhost", "/api/platform/session", "10.0.1.1").andExpect(status().isUnauthorized());
        }
        attempt("plataforma.localhost", "/api/platform/session", "10.0.1.1").andExpect(status().isTooManyRequests());
    }

    private ResultActions attempt(String host, String path, String clientIp) throws Exception {
        return mvc.perform(post(path)
                .with(request -> {
                    request.setServerName(host);
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nadie@relay.test\",\"password\":\"incorrecta-123\"}"));
    }
}
