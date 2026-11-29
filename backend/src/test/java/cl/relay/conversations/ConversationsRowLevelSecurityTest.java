package cl.relay.conversations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.conversations.WidgetConversations.StartRequest;
import cl.relay.conversations.WidgetConversations.Started;
import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelView;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.support.ConversationFixtures;
import cl.relay.users.SecureTokens;
import cl.relay.users.UserAccounts;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Row level security and the keys of the phase 3 tables, through the app's own connection role (no BYPASSRLS), and the
 * two SECURITY DEFINER functions the widget uses before it knows its organization.
 */
@SpringBootTest
class ConversationsRowLevelSecurityTest {

    @Autowired
    OrganizationService organizations;

    @Autowired
    MemberAdministration administration;

    @Autowired
    UserAccounts users;

    @Autowired
    StructureAdministration structure;

    @Autowired
    WidgetConversations widget;

    @Autowired
    VisitorTokens visitorTokens;

    @Autowired
    JdbcClient jdbc;

    ConversationFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new ConversationFixtures(organizations, administration, users, structure, jdbc);
    }

    @Test
    void aTenantSeesOnlyItsOwnContactsTokensConversationsAndMessages() {
        Tenant first = tenant();
        Tenant second = tenant();

        assertThat(count(first.organization(), "contact", second.contact())).isZero();
        assertThat(count(first.organization(), "visitor_token", second.visitorToken()))
                .isZero();
        assertThat(count(first.organization(), "conversation", second.conversation()))
                .isZero();
        assertThat(count(first.organization(), "message", second.message())).isZero();

        assertThat(fixtures.read(first.organization(), "SELECT count(*) FROM conversation", Long.class))
                .isEqualTo(1L);
        assertThat(fixtures.read(first.organization(), "SELECT count(*) FROM message", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void withoutATenantNothingIsVisible() {
        tenant();

        for (String table : List.of("contact", "visitor_token", "conversation", "message")) {
            assertThat(jdbc.sql("SELECT count(*) FROM " + table)
                            .query(Long.class)
                            .single())
                    .as(table)
                    .isZero();
        }
    }

    @Test
    void aTenantCannotWriteRowsOfAnotherTenant() {
        Tenant first = tenant();
        Tenant second = tenant();

        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO contact (organization_id, name) VALUES (?, 'Intrusa')",
                        second.organization()))
                .rootCause()
                .hasMessageContaining("row-level security");
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO conversation (organization_id, channel_id, site_id, team_id, contact_id)"
                                + " VALUES (?, ?, ?, ?, ?)",
                        second.organization(),
                        second.channel(),
                        second.site(),
                        second.team(),
                        second.contact()))
                .rootCause()
                .hasMessageContaining("row-level security");
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO message (organization_id, conversation_id, sender_type, body)"
                                + " VALUES (?, ?, 'CONTACT', 'Intrusa')",
                        second.organization(),
                        second.conversation()))
                .rootCause()
                .hasMessageContaining("row-level security");
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO visitor_token (organization_id, contact_id, channel_id, token_hash, expires_at)"
                                + " VALUES (?, ?, ?, ?, now() + interval '1 day')",
                        second.organization(),
                        second.contact(),
                        second.channel(),
                        "hash-intrusa"))
                .rootCause()
                .hasMessageContaining("row-level security");
    }

    @Test
    void aTenantCannotChangeOrDeleteRowsOfAnotherTenant() {
        Tenant first = tenant();
        Tenant second = tenant();

        int updated = fixtures.write(
                first.organization(),
                "UPDATE conversation SET status = 'CLOSED', closed_at = now() WHERE id = ?",
                second.conversation());
        int deleted = fixtures.write(first.organization(), "DELETE FROM message WHERE id = ?", second.message());

        assertThat(updated).isZero();
        assertThat(deleted).isZero();
        assertThat(fixtures.read(
                        second.organization(),
                        "SELECT status FROM conversation WHERE id = ?",
                        String.class,
                        second.conversation()))
                .isEqualTo("WAITING");
    }

    @Test
    void compositeKeysRejectReferencesAcrossTenantsEvenWhenRowSecurityAllowsTheRow() {
        Tenant first = tenant();
        Tenant second = tenant();

        // The row belongs to the bound organization, so RLS allows it; the keys name another organization's rows
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO conversation (organization_id, channel_id, site_id, team_id, contact_id)"
                                + " VALUES (?, ?, ?, ?, ?)",
                        first.organization(),
                        second.channel(),
                        first.site(),
                        first.team(),
                        first.contact()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO conversation (organization_id, channel_id, site_id, team_id, contact_id)"
                                + " VALUES (?, ?, ?, ?, ?)",
                        first.organization(),
                        first.channel(),
                        first.site(),
                        second.team(),
                        first.contact()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO visitor_token (organization_id, contact_id, channel_id, token_hash, expires_at)"
                                + " VALUES (?, ?, ?, ?, now() + interval '1 day')",
                        first.organization(),
                        second.contact(),
                        first.channel(),
                        "hash-cruzado"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "INSERT INTO message (organization_id, conversation_id, sender_type, body)"
                                + " VALUES (?, ?, 'CONTACT', 'Cruzado')",
                        first.organization(),
                        second.conversation()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> fixtures.write(
                        first.organization(),
                        "UPDATE conversation SET status = 'ASSIGNED', assigned_member_id = ? WHERE id = ?",
                        second.member(),
                        first.conversation()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void widgetChannelFunctionReturnsOnlyEnabledChannelsOfActiveOrganizations() {
        Tenant tenant = tenant();

        assertThat(widgetChannel(tenant.publicKey())).contains(tenant.channel());

        fixtures.setChannelEnabled(tenant.organization(), tenant.channel(), false);
        assertThat(widgetChannel(tenant.publicKey())).isEmpty();
        fixtures.setChannelEnabled(tenant.organization(), tenant.channel(), true);

        fixtures.suspend(tenant.organization());
        assertThat(widgetChannel(tenant.publicKey())).isEmpty();
        fixtures.reactivate(tenant.organization());
        assertThat(widgetChannel(tenant.publicKey())).contains(tenant.channel());

        assertThat(widgetChannel("pk_no_existe_en_relay")).isEmpty();
    }

    @Test
    void visitorTokenFunctionReturnsTheOrganizationOnlyWhileTheTokenIsValid() {
        Tenant tenant = tenant();
        String hash = SecureTokens.hash(tenant.token());

        assertThat(tokenOrganization(hash)).contains(tenant.organization());

        fixtures.write(
                tenant.organization(),
                "UPDATE visitor_token SET expires_at = now() - interval '1 minute' WHERE id = ?",
                tenant.visitorToken());

        assertThat(tokenOrganization(hash)).isEmpty();
        assertThat(visitorTokens.authenticate(tenant.token())).isEmpty();
        assertThat(tokenOrganization(SecureTokens.hash("token-que-nunca-existio")))
                .isEmpty();
    }

    private long count(UUID organization, String table, UUID id) {
        return fixtures.read(organization, "SELECT count(*) FROM " + table + " WHERE id = ?", Long.class, id);
    }

    private Optional<UUID> widgetChannel(String publicKey) {
        return jdbc.sql("SELECT channel_id FROM widget_channel(?)")
                .param(publicKey)
                .query(UUID.class)
                .optional();
    }

    private Optional<UUID> tokenOrganization(String hash) {
        return jdbc.sql("SELECT visitor_token_organization(?)")
                .param(hash)
                .query(UUID.class)
                .optional();
    }

    /** An organization with one channel, and one visitor who wrote a conversation through it. */
    private Tenant tenant() {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID team = fixtures.team(organization, actor, company, "SAC");
        SiteView site = fixtures.site(organization, actor, company, "Centro");
        ChannelView channel = fixtures.channel(organization, actor, site.id(), List.of(team));
        Started started = widget.start(
                channel.publicKey(), null, new StartRequest(team, null, null, null, "Hola, necesito ayuda."));
        UUID conversation = started.conversation().id();
        UUID contact = fixtures.read(
                organization, "SELECT contact_id FROM conversation WHERE id = ?", UUID.class, conversation);
        UUID visitorToken = fixtures.read(
                organization, "SELECT visitor_token_id FROM conversation WHERE id = ?", UUID.class, conversation);
        UUID message = started.messages().get(0).id();
        return new Tenant(
                organization,
                channel.id(),
                channel.publicKey(),
                site.id(),
                team,
                owner.id(),
                contact,
                visitorToken,
                conversation,
                message,
                started.token());
    }

    private record Tenant(
            UUID organization,
            UUID channel,
            String publicKey,
            UUID site,
            UUID team,
            UUID member,
            UUID contact,
            UUID visitorToken,
            UUID conversation,
            UUID message,
            String token) {}
}
