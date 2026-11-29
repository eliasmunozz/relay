package cl.relay.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.ai.AiUnavailableException.Reason;
import cl.relay.organizations.NewOrganization;
import cl.relay.organizations.OrganizationService;
import cl.relay.support.FakeAiClient;
import cl.relay.tenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Settings, the monthly limit and the usage of each organization (with the fake client instead of the API). */
@SpringBootTest
class AiServiceTest {

    @Autowired
    AiService ai;

    @Autowired
    FakeAiClient client;

    @Autowired
    OrganizationService organizations;

    @Autowired
    JdbcClient jdbc;

    UUID organization;

    @BeforeEach
    void setUp() {
        client.reset();
        organization = newOrganization();
    }

    @Test
    void aiIsOffUntilThePlatformEnablesIt() {
        AiStatus status = ai.status(organization);

        assertThat(status).isEqualTo(new AiStatus(true, false, AiService.DEFAULT_MONTHLY_TOKEN_LIMIT, 0));
        assertThat(status.available()).isFalse();
        assertThatThrownBy(() -> ai.complete(organization, AiPurpose.CLASSIFY, request()))
                .isInstanceOfSatisfying(
                        AiUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(Reason.DISABLED));
        assertThat(client.sent()).isEmpty();
    }

    @Test
    void recordsWhatEachCallSpentForItsOrganizationOnly() {
        ai.configure(organization, true, 10_000);
        client.answerText("hola");

        AiResult result = ai.complete(organization, AiPurpose.CLASSIFY, request());

        assertThat(result.text()).isEqualTo("hola");
        assertThat(client.sent())
                .singleElement()
                .satisfies(sent -> assertThat(sent.model()).isEqualTo("claude-haiku-5-5"));
        assertThat(ai.status(organization).usedThisMonth()).isEqualTo(120);
        assertThat(TenantContext.callAs(
                        organization,
                        () -> jdbc.sql("SELECT purpose FROM ai_usage")
                                .query(String.class)
                                .single()))
                .isEqualTo("CLASSIFY");
        assertThat(ai.status(newOrganization()).usedThisMonth()).isZero();
    }

    @Test
    void stopsWhenTheMonthlyLimitIsSpent() {
        ai.configure(organization, true, 100);

        ai.complete(organization, AiPurpose.REPORT, request());
        ai.complete(organization, AiPurpose.REPORT, request());

        assertThat(ai.status(organization).usedThisMonth()).isEqualTo(30);
        ai.configure(organization, true, 30);
        assertThatThrownBy(() -> ai.complete(organization, AiPurpose.REPORT, request()))
                .isInstanceOfSatisfying(
                        AiUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(Reason.LIMIT_REACHED));
    }

    @Test
    void withoutAKeyNothingIsSent() {
        ai.configure(organization, true, 10_000);
        client.setConfigured(false);

        assertThatThrownBy(() -> ai.complete(organization, AiPurpose.ASSISTANT, request()))
                .isInstanceOfSatisfying(
                        AiUnavailableException.class,
                        e -> assertThat(e.reason()).isEqualTo(Reason.NOT_CONFIGURED));
        assertThat(client.sent()).isEmpty();
    }

    private static AiRequest request() {
        return AiRequest.text(AiModelTier.FAST, "Responde breve.", List.of(AiMessage.user("Hola")), 50);
    }

    private UUID newOrganization() {
        String slug = "ia-" + UUID.randomUUID().toString().substring(0, 8);
        return organizations.create(new NewOrganization("Tienda IA", slug)).id();
    }
}
