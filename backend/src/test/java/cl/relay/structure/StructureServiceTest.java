package cl.relay.structure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cl.relay.members.Actor;
import cl.relay.members.MemberActionForbiddenException;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Membership;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.organizations.OrganizationService;
import cl.relay.support.TestTeams;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The rules of the structure, through the services, with the organization bound as the panel binds it. */
@SpringBootTest
class StructureServiceTest {

    private static final String WIDGET = "https://widget.localhost";

    @Autowired
    private OrganizationService organizations;

    @Autowired
    private MemberAdministration administration;

    @Autowired
    private UserAccounts users;

    @Autowired
    private StructureQueries queries;

    @Autowired
    private StructureAdministration structure;

    @Autowired
    private JdbcClient jdbc;

    private TestTeams teams;

    @BeforeEach
    void setUp() {
        teams = new TestTeams(organizations, administration, users);
    }

    @Test
    void companyNamesAreUniquePerOrganizationWhateverTheCase() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID ventas = TenantContext.callAs(org, () -> structure.createCompany(owner, "Ventas"))
                .id();

        assertConflict(
                "Nombre repetido",
                "Ya existe una empresa con ese nombre.",
                () -> TenantContext.callAs(org, () -> structure.createCompany(owner, " ventas ")));
        assertConflict(
                "Nombre repetido",
                "Ya existe una empresa con ese nombre.",
                () -> TenantContext.callAs(org, () -> structure.renameCompany(owner, defaultCompany(org), "VENTAS")));
        // The same name is fine in another organization, and a company may take its own name in another case
        UUID other = teams.organization();
        TenantContext.callAs(other, () -> structure.createCompany(owner(other), "Ventas"));
        assertThat(TenantContext.callAs(org, () -> structure.renameCompany(owner, ventas, "VENTAS"))
                        .name())
                .isEqualTo("VENTAS");
    }

    @Test
    void siteAndAreaNamesAreUniquePerCompany() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID first = defaultCompany(org);
        UUID second = TenantContext.callAs(org, () -> structure.createCompany(owner, "Segunda"))
                .id();

        TenantContext.callAs(org, () -> structure.createSite(owner, first, "Centro", null));
        TenantContext.callAs(org, () -> structure.createSite(owner, second, "Centro", null));
        assertConflict(
                "Nombre repetido",
                "Ya existe un sitio con ese nombre en la empresa.",
                () -> TenantContext.callAs(org, () -> structure.createSite(owner, first, "centro", null)));

        TenantContext.callAs(org, () -> structure.createTeam(owner, first, "SAC"));
        TenantContext.callAs(org, () -> structure.createTeam(owner, second, "SAC"));
        assertConflict(
                "Nombre repetido",
                "Ya existe un área con ese nombre en la empresa.",
                () -> TenantContext.callAs(org, () -> structure.createTeam(owner, first, "Sac")));
    }

    @Test
    void invalidFieldsAreAllReportedWithTheFormMessages() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);

        StructureInvalidException failure = assertThrows(
                StructureInvalidException.class,
                () -> TenantContext.callAs(org, () -> structure.createSite(owner, company, "  ", "ftp://tienda.cl")));

        assertThat(failure.errors())
                .containsEntry("name", "Escribe el nombre.")
                .containsEntry("url", "Escribe la dirección completa, como https://tienda.cl.");
    }

    @Test
    void siteUrlIsOptionalAndKeepsItsSchemeLowerCase() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);

        SiteView site = TenantContext.callAs(
                org, () -> structure.createSite(owner, company, "Tienda Sur", "HTTPS://Tienda.cl/sur"));
        assertThat(site.url()).isEqualTo("https://Tienda.cl/sur");
        assertThat(site.channel()).isNull();

        SiteView noUrl = TenantContext.callAs(org, () -> structure.updateSite(owner, site.id(), "Tienda Sur", " "));
        assertThat(noUrl.url()).isNull();
    }

    @Test
    void ownerSeesEveryCompanyAndItsChannels() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);
        SiteView site =
                TenantContext.callAs(org, () -> structure.createSite(owner, company, "Centro", "https://centro.cl"));
        TenantContext.callAs(org, () -> structure.createSite(owner, company, "Norte", null));
        TenantContext.callAs(org, () -> structure.createChannel(owner, site.id()));
        TenantContext.callAs(org, () -> structure.createTeam(owner, company, "SAC"));
        UUID other = TenantContext.callAs(org, () -> structure.createCompany(owner, "Otra"))
                .id();
        TenantContext.callAs(org, () -> structure.createTeam(owner, other, "Ventas"));

        StructureView view = TenantContext.callAs(org, () -> queries.structure(membership(org, owner)));

        assertThat(view.companies()).hasSize(2);
        CompanyView first = view.companies().stream()
                .filter(found -> found.id().equals(company))
                .findFirst()
                .orElseThrow();
        assertThat(first.sites()).extracting(SiteView::name).containsExactly("Centro", "Norte");
        assertThat(first.sites().get(0).channel()).isNotNull();
        assertThat(first.sites().get(1).channel()).isNull();
        assertThat(first.teams()).extracting(TeamView::name).containsExactly("SAC");
    }

    @Test
    void agentWithAWholeAreaSeesItOnEverySiteOfItsCompanyAndNoChannel() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);
        UUID centro = TenantContext.callAs(org, () -> structure.createSite(owner, company, "Centro", null))
                .id();
        UUID norte = TenantContext.callAs(org, () -> structure.createSite(owner, company, "Norte", null))
                .id();
        UUID sac = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "SAC"))
                .id();
        UUID ventas = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "Ventas"))
                .id();
        UUID otra = TenantContext.callAs(org, () -> structure.createCompany(owner, "Otra"))
                .id();
        UUID soporte = TenantContext.callAs(org, () -> structure.createTeam(owner, otra, "Soporte"))
                .id();
        TenantContext.callAs(org, () -> structure.createChannel(owner, centro));
        MemberView agent = teams.member(org, Role.AGENT);
        grant(org, agent, new TeamAccessEntry(sac, null));

        StructureView view = TenantContext.callAs(org, () -> queries.structure(membership(org, agent)));

        // The other company has nothing visible for this agent, so it is left out
        assertThat(view.companies()).hasSize(1);
        CompanyView visible = view.companies().get(0);
        assertThat(visible.id()).isEqualTo(company);
        assertThat(visible.sites()).extracting(SiteView::id).containsExactly(centro, norte);
        assertThat(visible.sites()).allMatch(site -> site.channel() == null);
        assertThat(visible.teams()).extracting(TeamView::id).containsExactly(sac);
        assertThat(visible.teams()).extracting(TeamView::id).doesNotContain(ventas, soporte);
    }

    @Test
    void agentWithASiteAccessSeesOnlyThatSite() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);
        UUID centro = TenantContext.callAs(org, () -> structure.createSite(owner, company, "Centro", null))
                .id();
        UUID norte = TenantContext.callAs(org, () -> structure.createSite(owner, company, "Norte", null))
                .id();
        UUID ventas = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "Ventas"))
                .id();
        UUID sac = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "SAC"))
                .id();
        MemberView agent = teams.member(org, Role.AGENT);
        grant(org, agent, new TeamAccessEntry(ventas, norte));

        StructureView view = TenantContext.callAs(org, () -> queries.structure(membership(org, agent)));

        CompanyView visible = view.companies().get(0);
        assertThat(visible.sites()).extracting(SiteView::id).containsExactly(norte);
        assertThat(visible.sites()).extracting(SiteView::id).doesNotContain(centro);
        assertThat(visible.teams()).extracting(TeamView::id).containsExactly(ventas);
        assertThat(visible.teams()).extracting(TeamView::id).doesNotContain(sac);
    }

    @Test
    void agentSeesAnAreaOfACompanyWithoutSitesAsTheCompany() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = TenantContext.callAs(org, () -> structure.createCompany(owner, "Solo áreas"))
                .id();
        UUID team = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "Cobranza"))
                .id();
        MemberView agent = teams.member(org, Role.AGENT);
        grant(org, agent, new TeamAccessEntry(team, null));

        StructureView view = TenantContext.callAs(org, () -> queries.structure(membership(org, agent)));

        assertThat(view.companies()).extracting(CompanyView::name).containsExactly("Solo áreas");
        assertThat(view.companies().get(0).sites()).isEmpty();
    }

    @Test
    void theOnlyCompanyCannotBeDeletedAndACompanyInUseCannotEither() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID first = defaultCompany(org);

        assertConflict(
                "No se puede eliminar",
                "No puedes eliminar la única empresa.",
                () -> TenantContext.runAs(org, () -> structure.deleteCompany(owner, first)));

        UUID second = TenantContext.callAs(org, () -> structure.createCompany(owner, "Segunda"))
                .id();
        TenantContext.callAs(org, () -> structure.createSite(owner, second, "Sitio", null));
        assertConflict(
                "No se puede eliminar",
                "Primero elimina sus sitios y áreas.",
                () -> TenantContext.runAs(org, () -> structure.deleteCompany(owner, second)));

        TenantContext.runAs(org, () -> structure.deleteCompany(owner, first));
        assertThat(count(org, "select count(*) from company")).isEqualTo(1L);
    }

    @Test
    void deletingASiteRemovesItsChannelAndDeletingAnAreaRemovesItsAccessAndPlace() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);
        UUID site = TenantContext.callAs(org, () -> structure.createSite(owner, company, "Centro", null))
                .id();
        UUID team = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "SAC"))
                .id();
        ChannelView channel = TenantContext.callAs(org, () -> structure.createChannel(owner, site));
        TenantContext.callAs(org, () -> structure.updateChannel(owner, channel.id(), settings(List.of(team))));
        MemberView agent = teams.member(org, Role.AGENT);
        grant(org, agent, new TeamAccessEntry(team, null));

        TenantContext.runAs(org, () -> structure.deleteTeam(owner, team));
        assertThat(count(org, "select count(*) from channel_team")).isZero();
        assertThat(count(org, "select count(*) from team_access")).isZero();

        TenantContext.runAs(org, () -> structure.deleteSite(owner, site));
        assertThat(count(org, "select count(*) from channel")).isZero();
        assertThat(count(org, "select count(*) from site")).isZero();
    }

    @Test
    void channelOffersAreasOfItsOwnCompanyOnly() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID company = defaultCompany(org);
        UUID site = TenantContext.callAs(org, () -> structure.createSite(owner, company, "Centro", null))
                .id();
        UUID mine = TenantContext.callAs(org, () -> structure.createTeam(owner, company, "SAC"))
                .id();
        UUID other = TenantContext.callAs(org, () -> structure.createCompany(owner, "Otra"))
                .id();
        UUID theirs = TenantContext.callAs(org, () -> structure.createTeam(owner, other, "Ventas"))
                .id();
        UUID channel = TenantContext.callAs(org, () -> structure.createChannel(owner, site))
                .id();

        assertThatThrownBy(() -> TenantContext.callAs(
                        org, () -> structure.updateChannel(owner, channel, settings(List.of(mine, theirs)))))
                .isInstanceOfSatisfying(
                        StructureInvalidException.class,
                        failure -> assertThat(failure.errors())
                                .containsExactly(Map.entry("teamIds", "Elige áreas de la misma empresa.")));
        assertThatThrownBy(() -> TenantContext.callAs(
                        org, () -> structure.updateChannel(owner, channel, settings(List.of(UUID.randomUUID())))))
                .isInstanceOf(StructureInvalidException.class);

        // Kept in the order given
        ChannelView saved =
                TenantContext.callAs(org, () -> structure.updateChannel(owner, channel, settings(List.of(mine))));
        assertThat(saved.teamIds()).containsExactly(mine);
        assertThat(saved.companyId()).isEqualTo(company);
    }

    @Test
    void allowedOriginsAreNormalizedAndCheckedOneByOne() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID site = TenantContext.callAs(org, () -> structure.createSite(owner, defaultCompany(org), "Centro", null))
                .id();
        UUID channel = TenantContext.callAs(org, () -> structure.createChannel(owner, site))
                .id();

        ChannelView saved = TenantContext.callAs(
                org,
                () -> structure.updateChannel(
                        owner,
                        channel,
                        withOrigins(List.of(
                                "HTTPS://Tienda.CL/", "https://tienda.cl:443", "http://tienda.localhost:8080", " "))));
        assertThat(saved.allowedOrigins()).containsExactly("https://tienda.cl", "http://tienda.localhost:8080");

        for (String invalid : List.of(
                "https://tienda.cl/productos",
                "tienda.cl",
                "http://tienda.cl",
                "https://tienda.cl?x=1",
                "https://user@tienda.cl",
                "https://tienda.cl:99999")) {
            assertOriginRejected(org, owner, channel, List.of(invalid));
        }
        List<String> twentyOne = java.util.stream.IntStream.range(0, 21)
                .mapToObj(i -> "https://tienda" + i + ".cl")
                .toList();
        assertOriginRejected(org, owner, channel, twentyOne);
    }

    @Test
    void theOriginOfTheSiteAddressIsAllowedByANewChannel() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID site = TenantContext.callAs(
                        org,
                        () -> structure.createSite(
                                owner, defaultCompany(org), "Tienda Sur", "https://Tienda.cl/productos"))
                .id();

        ChannelView channel = TenantContext.callAs(org, () -> structure.createChannel(owner, site));

        assertThat(channel.name()).isEqualTo("Tienda Sur");
        assertThat(channel.welcomeMessage()).isEqualTo(StructureAdministration.DEFAULT_WELCOME);
        assertThat(channel.nameField()).isEqualTo(FieldMode.OPTIONAL);
        assertThat(channel.emailField()).isEqualTo(FieldMode.REQUIRED);
        assertThat(channel.rutField()).isEqualTo(FieldMode.OPTIONAL);
        assertThat(channel.allowedOrigins()).containsExactly("https://tienda.cl");
        assertThat(channel.enabled()).isTrue();
        assertThat(channel.teamIds()).isEmpty();
        assertThat(channel.publicKey()).startsWith("pk_").hasSize(46);
        assertThat(channel.snippet())
                .isEqualTo("<script src=\"" + WIDGET + "/widget.js\" data-channel=\"" + channel.publicKey()
                        + "\" async></script>");

        assertConflict(
                "Ya tiene canal",
                "Este sitio ya tiene un canal.",
                () -> TenantContext.callAs(org, () -> structure.createChannel(owner, site)));
    }

    @Test
    void rotatingTheKeyReplacesTheKeyAndTheSnippet() {
        UUID org = teams.organization();
        Actor owner = owner(org);
        UUID site = TenantContext.callAs(org, () -> structure.createSite(owner, defaultCompany(org), "Centro", null))
                .id();
        ChannelView before = TenantContext.callAs(org, () -> structure.createChannel(owner, site));

        ChannelView after = TenantContext.callAs(org, () -> structure.rotateKey(owner, before.id()));

        assertThat(after.publicKey()).startsWith("pk_").isNotEqualTo(before.publicKey());
        assertThat(after.snippet()).contains(after.publicKey()).doesNotContain(before.publicKey());
    }

    @Test
    void agentCannotChangeTheStructure() {
        UUID org = teams.organization();
        MemberView agent = teams.member(org, Role.AGENT);
        Actor actor = Actor.of(membership(org, agent));
        UUID company = defaultCompany(org);

        assertThatThrownBy(() -> TenantContext.callAs(org, () -> structure.createCompany(actor, "Intrusa")))
                .isInstanceOf(MemberActionForbiddenException.class);
        assertThatThrownBy(() -> TenantContext.callAs(org, () -> structure.createSite(actor, company, "Sitio", null)))
                .isInstanceOf(MemberActionForbiddenException.class);
        assertThatThrownBy(() -> TenantContext.callAs(org, () -> structure.createChannel(actor, company)))
                .isInstanceOf(MemberActionForbiddenException.class);
    }

    private void assertOriginRejected(UUID org, Actor owner, UUID channel, List<String> origins) {
        assertThatThrownBy(() ->
                        TenantContext.callAs(org, () -> structure.updateChannel(owner, channel, withOrigins(origins))))
                .isInstanceOfSatisfying(
                        StructureInvalidException.class,
                        failure -> assertThat(failure.errors()).containsOnlyKeys("allowedOrigins"));
    }

    private void assertConflict(String title, String detail, Runnable action) {
        StructureConflictException failure = assertThrows(StructureConflictException.class, action::run);
        assertThat(failure.title()).isEqualTo(title);
        assertThat(failure.getMessage()).isEqualTo(detail);
    }

    /** The owner of a new organization (created with it, so the only one). */
    private Actor owner(UUID org) {
        MemberView owner = teams.member(org, Role.OWNER);
        return new Actor(org, owner.id(), Role.OWNER);
    }

    private UUID defaultCompany(UUID org) {
        return TenantContext.callAs(
                org,
                () -> jdbc.sql("select id from company order by created_at limit 1")
                        .query(UUID.class)
                        .single());
    }

    private void grant(UUID org, MemberView agent, TeamAccessEntry entry) {
        TenantContext.callAs(
                org, () -> administration.replaceTeamAccess(Actor.platform(org), agent.id(), List.of(entry)));
    }

    private static Membership membership(UUID org, MemberView member) {
        return new Membership(org, "Organización", member.id(), member.role());
    }

    private static Membership membership(UUID org, Actor actor) {
        return new Membership(org, "Organización", actor.memberId(), actor.role());
    }

    private long count(UUID org, String sql) {
        return TenantContext.callAs(org, () -> jdbc.sql(sql).query(Long.class).single());
    }

    private static ChannelSettings settings(List<UUID> teamIds) {
        return new ChannelSettings(
                "Chat de la tienda",
                "Hola",
                FieldMode.REQUIRED,
                FieldMode.REQUIRED,
                FieldMode.HIDDEN,
                List.of("https://tienda.cl"),
                true,
                teamIds);
    }

    private static ChannelSettings withOrigins(List<String> origins) {
        return new ChannelSettings(
                "Chat", "Hola", FieldMode.OPTIONAL, FieldMode.REQUIRED, FieldMode.OPTIONAL, origins, true, List.of());
    }
}
