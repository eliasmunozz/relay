package cl.relay.insights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.ai.AiService;
import cl.relay.ai.AiUnavailableException;
import cl.relay.insights.ReportSummary.Count;
import cl.relay.members.MemberAdministration;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.support.ConversationRows;
import cl.relay.support.ConversationRows.Scene;
import cl.relay.support.FakeAiClient;
import cl.relay.users.UserAccounts;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The numbers of a period and the written report, with the fake client playing the model. */
@SpringBootTest
class InsightReportsTest {

    @Autowired
    InsightReports reports;

    @Autowired
    ConversationAnalyzer analyzer;

    @Autowired
    AiService ai;

    @Autowired
    FakeAiClient client;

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

    ConversationRows rows;
    Scene scene;
    LocalDate today;

    @BeforeEach
    void setUp() {
        client.reset();
        rows = new ConversationRows(
                new ConversationFixtures(organizations, administration, users, structure, jdbc), jdbc);
        scene = rows.scene();
        ai.configure(scene.organization(), true, 1_000_000);
        today = LocalDate.now(ZoneId.of("America/Santiago"));
    }

    @Test
    void summarizesThePeriodFromTheAnalysis() {
        rows.conversation(scene, "CLOSED", "C:Mi pedido no llega", "M:Sale hoy");
        rows.conversation(scene, "CLOSED", "C:¿Tienen la carpa en verde?", "M:Sí");
        rows.conversation(scene, "WAITING", "C:Hola");
        client.answerTool(
                ConversationAnalyzer.TOOL,
                analysis("Despacho y seguimiento", "Pedido atrasado", "COMPLAINT", "NEGATIVE", false, "Carpa"));
        client.answerTool(
                ConversationAnalyzer.TOOL,
                analysis("Stock y tallas", "Colores de carpa", "QUESTION", "POSITIVE", true, "carpa"));
        analyzer.analyzePending(scene.organization(), 10);

        ReportSummary summary = reports.summary(scene.organization(), period());

        assertThat(summary.conversations()).isEqualTo(3);
        assertThat(summary.closed()).isEqualTo(2);
        assertThat(summary.analyzed()).isEqualTo(2);
        assertThat(summary.resolved()).isEqualTo(1);
        assertThat(summary.firstResponseMinutes()).isNotNull().isLessThan(1.0);
        assertThat(summary.categories())
                .extracting(Count::label)
                .containsExactly("Despacho y seguimiento", "Stock y tallas");
        assertThat(summary.products()).singleElement().satisfies(product -> {
            assertThat(product.label()).isEqualToIgnoringCase("carpa");
            assertThat(product.count()).isEqualTo(2);
        });
        assertThat(summary.sentiment())
                .extracting(Count::label, Count::count)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Positivo", 1L),
                        org.assertj.core.groups.Tuple.tuple("Neutral", 0L),
                        org.assertj.core.groups.Tuple.tuple("Negativo", 1L));
        assertThat(summary.teams())
                .extracting(Count::label, Count::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Ventas", 3L));
        assertThat(summary.weeks().stream()
                        .mapToLong(ReportSummary.Week::conversations)
                        .sum())
                .isEqualTo(3);

        ReportSummary otherSite = reports.summary(
                scene.organization(), new ReportFilter(today, today, java.util.UUID.randomUUID(), null));
        assertThat(otherSite.conversations()).isZero();
        assertThat(otherSite.weeks()).hasSize(1);
    }

    @Test
    void draftsAReportFromTheNumbersAndKeepsItForTheOrganizationOnly() {
        rows.conversation(scene, "CLOSED", "C:Mi pedido no llega, soy Juan Pérez", "M:Sale hoy");
        client.answerTool(
                ConversationAnalyzer.TOOL,
                analysis("Despacho y seguimiento", "Pedido atrasado", "COMPLAINT", "NEGATIVE", true, "Carpa"));
        analyzer.analyzePending(scene.organization(), 10);
        client.answerTool(
                InsightReports.TOOL,
                Map.of(
                        "headline", "Los despachos atrasados concentran los reclamos",
                        "findings",
                                List.of(
                                        Map.of("title", "Despacho", "detail", "1 de 1 conversaciones."),
                                        Map.of("title", "Sin detalle")),
                        "recommendations", List.of("Avisa el estado del pedido por correo.", "  ")));

        InsightReport report = reports.generate(scene.organization(), null, period());

        assertThat(report.headline()).isEqualTo("Los despachos atrasados concentran los reclamos");
        assertThat(report.findings()).containsExactly(new InsightReport.Finding("Despacho", "1 de 1 conversaciones."));
        assertThat(report.recommendations()).containsExactly("Avisa el estado del pedido por correo.");
        assertThat(report.scopeLabel()).isEqualTo("Todos los sitios · Todas las áreas");
        assertThat(report.analyzed()).isEqualTo(1);
        assertThat(reports.list(scene.organization()))
                .extracting(InsightReport::id)
                .containsExactly(report.id());

        FakeAiClient.Sent sent = client.sent().getLast();
        assertThat(sent.request().requiredTool()).isEqualTo(InsightReports.TOOL);
        String data = sent.request().messages().getFirst().text();
        assertThat(data)
                .startsWith("<datos>")
                .contains("Despacho y seguimiento: El cliente consultó y se le respondió.")
                .doesNotContain("Juan Pérez");

        Scene other = rows.scene();
        assertThat(reports.list(other.organization())).isEmpty();
    }

    @Test
    void refusesWithoutAnalysisAnUnusableAnswerAndABadPeriod() {
        rows.conversation(scene, "CLOSED", "C:Hola", "M:Hola");
        assertThatThrownBy(() -> reports.generate(scene.organization(), null, period()))
                .isInstanceOf(NothingToReportException.class);
        assertThat(client.sent()).isEmpty();

        client.answerTool(ConversationAnalyzer.TOOL, analysis("Otro", "Saludo", "OTHER", "NEUTRAL", true, "Nada"));
        analyzer.analyzePending(scene.organization(), 10);
        client.answerText("No puedo");
        assertThatThrownBy(() -> reports.generate(scene.organization(), null, period()))
                .isInstanceOf(AiUnavailableException.class);
        assertThat(reports.list(scene.organization())).isEmpty();

        assertThatThrownBy(() ->
                        reports.summary(scene.organization(), new ReportFilter(today, today.minusDays(1), null, null)))
                .isInstanceOf(InvalidReportFilterException.class)
                .hasMessage("La fecha final no puede ser anterior a la inicial.");
        assertThatThrownBy(() ->
                        reports.summary(scene.organization(), new ReportFilter(today.minusYears(2), today, null, null)))
                .isInstanceOf(InvalidReportFilterException.class);
    }

    private ReportFilter period() {
        return new ReportFilter(today.minusDays(29), today, null, null);
    }

    private static Map<String, Object> analysis(
            String category, String topic, String kind, String sentiment, boolean resolved, String product) {
        return Map.of(
                "category", category,
                "topic", topic,
                "kind", kind,
                "sentiment", sentiment,
                "resolved", resolved,
                "products", List.of(product),
                "summary", "El cliente consultó y se le respondió.");
    }
}
