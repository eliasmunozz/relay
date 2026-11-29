package cl.relay.devdata.internal;

import static org.assertj.core.api.Assertions.assertThat;

import cl.relay.devdata.internal.DemoScript.Outcome;
import cl.relay.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/** The example data: written once, again only on reset, and every row inside its own organization. */
@SpringBootTest
class DemoDataSeederTest {

    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    Clock clock;

    @Autowired
    PasswordEncoder passwordEncoder;

    DemoDataSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new DemoDataSeeder(jdbc, tx, clock, passwordEncoder.encode("demo-relay-2026"));
        seeder.seed(true);
    }

    @Test
    void runningAgainChangesNothingAndResetWritesTheSameDataAgain() {
        Map<String, Long> before = counts(DemoDataSeeder.ANDES);

        seeder.seed(false);
        assertThat(counts(DemoDataSeeder.ANDES)).isEqualTo(before);
        assertThat(demoOrganizations()).isEqualTo(3L);

        UUID oldId = organization(DemoDataSeeder.ANDES);
        seeder.seed(true);
        assertThat(organization(DemoDataSeeder.ANDES)).isNotEqualTo(oldId);
        assertThat(counts(DemoDataSeeder.ANDES)).isEqualTo(before);
        assertThat(demoOrganizations()).isEqualTo(3L);
        assertThat(jdbc.sql("SELECT count(*) FROM app_user WHERE email = 'catalina@andesoutdoor.test'")
                        .query(Long.class)
                        .single())
                .isEqualTo(1L);
    }

    @Test
    void writesTheScriptsWithTheirStatusesInsideEachOrganization() {
        UUID andes = organization(DemoDataSeeder.ANDES);
        UUID cafe = organization(DemoDataSeeder.CAFE);
        List<DemoScript> scripts = DemoConversations.andesOutdoor();

        assertThat(count(andes, "SELECT count(*) FROM conversation")).isEqualTo(scripts.size());
        assertThat(count(cafe, "SELECT count(*) FROM conversation"))
                .isEqualTo(DemoConversations.cafeOrigen().size());
        assertThat(count(andes, "SELECT count(*) FROM conversation WHERE status = 'WAITING'"))
                .isEqualTo(scripts.stream()
                        .filter(s -> s.outcome() == Outcome.WAITING)
                        .count());
        assertThat(count(andes, "SELECT count(*) FROM channel WHERE public_key = '" + DemoDataSeeder.CAFE_KEY + "'"))
                .isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM conversation")
                        .query(Long.class)
                        .single())
                .as("nothing is visible without an organization bound")
                .isZero();
        assertThat(jdbc.sql("SELECT status FROM organization WHERE slug = ?")
                        .param(DemoDataSeeder.LIBRERIA)
                        .query(String.class)
                        .single())
                .isEqualTo("SUSPENDED");
    }

    @Test
    void backdatedMessagesKeepTheirIdsInTimeOrder() {
        UUID andes = organization(DemoDataSeeder.ANDES);

        long outOfOrder = count(andes, """
                SELECT count(*) FROM (
                    SELECT row_number() OVER (PARTITION BY conversation_id ORDER BY id) AS by_id,
                           row_number() OVER (PARTITION BY conversation_id ORDER BY created_at) AS by_time
                    FROM message) m
                WHERE by_id <> by_time
                """);
        assertThat(outOfOrder).isZero();
        assertThat(count(andes, "SELECT count(*) FROM conversation c WHERE c.last_message_at > now()"))
                .isZero();
    }

    @Test
    void writesTheAiPartWithoutCallingTheApi() {
        UUID andes = organization(DemoDataSeeder.ANDES);
        UUID cafe = organization(DemoDataSeeder.CAFE);

        assertThat(count(andes, "SELECT count(*) FROM ai_settings WHERE enabled"))
                .isEqualTo(1L);
        assertThat(count(andes, """
                SELECT count(*) FROM ai_assistant a
                JOIN site s ON s.organization_id = a.organization_id AND s.id = a.site_id
                WHERE a.enabled AND a.name = 'relAI' AND s.name = 'Tienda online'
                """)).isEqualTo(1L);
        assertThat(count(andes, "SELECT count(*) FROM ai_assistant")).isEqualTo(1L);

        // The analysis is complete: each closed conversation was analyzed from its last message
        long closed = count(andes, "SELECT count(*) FROM conversation WHERE status = 'CLOSED'");
        assertThat(closed).isPositive();
        assertThat(count(andes, "SELECT count(*) FROM conversation_insight")).isEqualTo(closed);
        assertThat(count(andes, """
                SELECT count(*) FROM conversation c
                WHERE c.status = 'CLOSED'
                  AND NOT EXISTS (
                      SELECT 1 FROM conversation_insight i
                      WHERE i.conversation_id = c.id
                        AND i.analyzed_message_id = (
                            SELECT m.id FROM message m WHERE m.conversation_id = c.id ORDER BY m.id DESC LIMIT 1))
                """)).isZero();

        assertThat(count(andes, "SELECT count(*) FROM conversation WHERE status = 'AI' AND assigned_member_id IS NULL"))
                .isPositive();
        assertThat(count(andes, "SELECT count(*) FROM message WHERE sender_type = 'AI'"))
                .isPositive();
        assertThat(
                        count(
                                andes,
                                "SELECT count(*) FROM message WHERE sender_type = 'AI' AND sender_label IS DISTINCT FROM 'relAI'"))
                .isZero();
        assertThat(count(andes, "SELECT count(*) FROM message WHERE sender_type <> 'AI' AND sender_label IS NOT NULL"))
                .isZero();
        assertThat(count(andes, "SELECT count(*) FROM message WHERE body LIKE 'La IA derivó la conversación.%'"))
                .isPositive();

        assertThat(count(andes, "SELECT count(*) FROM insight_report")).isEqualTo(1L);

        Timestamp monthStart = Timestamp.from(YearMonth.now(clock.withZone(SANTIAGO))
                .atDay(1)
                .atStartOfDay(SANTIAGO)
                .toInstant());
        Timestamp now = Timestamp.from(clock.instant());
        long outsideTheMonth = TenantContext.callAs(
                andes,
                () -> jdbc.sql("SELECT count(*) FROM ai_usage WHERE created_at < ? OR created_at > ?")
                        .params(monthStart, now)
                        .query(Long.class)
                        .single());
        assertThat(outsideTheMonth).isZero();
        assertThat(count(andes, "SELECT count(*) FROM ai_usage")).isPositive();

        assertThat(count(cafe, "SELECT count(*) FROM conversation_insight")).isZero();
    }

    @Test
    void computesTheRutCheckDigit() {
        assertThat(DemoDataSeeder.checkDigit(11111111)).isEqualTo("1");
        assertThat(DemoDataSeeder.checkDigit(12345678)).isEqualTo("5");
        assertThat(DemoDataSeeder.checkDigit(6)).isEqualTo("K");
    }

    private Map<String, Long> counts(String slug) {
        UUID org = organization(slug);
        return Map.ofEntries(
                Map.entry("conversation", count(org, "SELECT count(*) FROM conversation")),
                Map.entry("message", count(org, "SELECT count(*) FROM message")),
                Map.entry("contact", count(org, "SELECT count(*) FROM contact")),
                Map.entry("member", count(org, "SELECT count(*) FROM member")),
                Map.entry("channel", count(org, "SELECT count(*) FROM channel")),
                Map.entry("ai_assistant", count(org, "SELECT count(*) FROM ai_assistant")),
                Map.entry("conversation_insight", count(org, "SELECT count(*) FROM conversation_insight")),
                Map.entry("insight_report", count(org, "SELECT count(*) FROM insight_report")),
                Map.entry("ai_usage", count(org, "SELECT count(*) FROM ai_usage")),
                Map.entry("insight_category", count(org, "SELECT count(*) FROM insight_category")));
    }

    private long count(UUID org, String sql) {
        return TenantContext.callAs(org, () -> jdbc.sql(sql).query(Long.class).single());
    }

    private UUID organization(String slug) {
        return jdbc.sql("SELECT id FROM organization WHERE slug = ?")
                .param(slug)
                .query(UUID.class)
                .single();
    }

    private long demoOrganizations() {
        return jdbc.sql("SELECT count(*) FROM organization WHERE slug IN (?, ?, ?)")
                .params(DemoDataSeeder.ANDES, DemoDataSeeder.CAFE, DemoDataSeeder.LIBRERIA)
                .query(Long.class)
                .single();
    }
}
