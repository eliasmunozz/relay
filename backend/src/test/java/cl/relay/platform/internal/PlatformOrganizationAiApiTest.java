package cl.relay.platform.internal;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.relay.organizations.NewOrganization;
import cl.relay.organizations.OrganizationService;
import cl.relay.support.FakeAiClient;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class PlatformOrganizationAiApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    OrganizationService organizations;

    @Autowired
    FakeAiClient client;

    String path;

    @BeforeEach
    void setUp() {
        client.reset();
        UUID id = organizations
                .create(new NewOrganization(
                        "Tienda IA", "ia-" + UUID.randomUUID().toString().substring(0, 8)))
                .id();
        path = "/api/platform/organizations/" + id + "/ai";
    }

    @Test
    void enablesAiWithALimitAndTestsTheConnection() throws Exception {
        mvc.perform(get(path).with(platform()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.usedThisMonth").value(0));

        mvc.perform(post(path + "/test").with(platform()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La IA está apagada para esta organización."));

        mvc.perform(put(path)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"monthlyTokenLimit\":50000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.monthlyTokenLimit").value(50000))
                .andExpect(jsonPath("$.available").value(true));

        client.answerText("listo");
        mvc.perform(post(path + "/test").with(platform()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("listo"));
        mvc.perform(get(path).with(platform()))
                .andExpect(jsonPath("$.usedThisMonth").value(120));
    }

    @Test
    void rejectsALimitOutOfRangeAndAnApiFailureSaysSo() throws Exception {
        mvc.perform(put(path)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"monthlyTokenLimit\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.monthlyTokenLimit").value("Usa un número entre 0 y 1.000.000.000."));

        mvc.perform(put(path)
                        .with(platform())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"monthlyTokenLimit\":1000}"))
                .andExpect(status().isOk());
        client.fail();
        mvc.perform(post(path + "/test").with(platform()).with(csrf()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.title").value("La IA no respondió"));
    }

    @Test
    void anUnknownOrganizationIsNotFound() throws Exception {
        mvc.perform(get("/api/platform/organizations/" + UUID.randomUUID() + "/ai")
                        .with(platform()))
                .andExpect(status().isNotFound());
    }

    private static RequestPostProcessor platform() {
        return request -> {
            request.setServerName("plataforma.localhost");
            return user("platform:admin@relay.local").roles("PLATFORM_ADMIN").postProcessRequest(request);
        };
    }
}
