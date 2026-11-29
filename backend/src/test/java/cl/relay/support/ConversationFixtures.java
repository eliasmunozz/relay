package cl.relay.support;

import cl.relay.members.Actor;
import cl.relay.members.MemberAdministration;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.organizations.OrganizationService;
import cl.relay.structure.ChannelSettings;
import cl.relay.structure.ChannelView;
import cl.relay.structure.FieldMode;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.UserAccounts;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Phase 3 data built through the real services (organization, structure, members, channels), each organization with
 * its own unique names. Every method binds the organization it works on.
 */
public final class ConversationFixtures {

    public static final String PANEL_HOST = "app.localhost";
    public static final String WIDGET_HOST = "widget.localhost";
    /** The address of a site: the origin of this address is what its new channels allow. */
    public static final String SITE_URL = "https://tienda.cl/productos";

    public static final String ALLOWED_ORIGIN = "https://tienda.cl";

    private final OrganizationService organizations;
    private final MemberAdministration administration;
    private final StructureAdministration structure;
    private final JdbcClient jdbc;
    private final TestTeams teams;

    public ConversationFixtures(
            OrganizationService organizations,
            MemberAdministration administration,
            UserAccounts users,
            StructureAdministration structure,
            JdbcClient jdbc) {
        this.organizations = organizations;
        this.administration = administration;
        this.structure = structure;
        this.jdbc = jdbc;
        this.teams = new TestTeams(organizations, administration, users);
    }

    public UUID organization() {
        return teams.organization();
    }

    /** A member who logs in with {@link TestTeams#PASSWORD}. */
    public MemberView member(UUID organization, Role role) {
        return teams.member(organization, role);
    }

    public static Actor actorOf(UUID organization, MemberView member) {
        return new Actor(organization, member.id(), member.role());
    }

    public UUID company(UUID organization) {
        return TenantContext.callAs(
                organization,
                () -> jdbc.sql("SELECT id FROM company ORDER BY created_at LIMIT 1")
                        .query(UUID.class)
                        .single());
    }

    public UUID team(UUID organization, Actor owner, UUID company, String name) {
        return TenantContext.callAs(
                organization, () -> structure.createTeam(owner, company, name).id());
    }

    public SiteView site(UUID organization, Actor owner, UUID company, String name) {
        return TenantContext.callAs(organization, () -> structure.createSite(owner, company, name, SITE_URL));
    }

    /** A channel of the site offering these areas, with every field optional. */
    public ChannelView channel(UUID organization, Actor owner, UUID site, List<UUID> teamIds) {
        return channel(organization, owner, site, teamIds, FieldMode.OPTIONAL, FieldMode.OPTIONAL, FieldMode.OPTIONAL);
    }

    public ChannelView channel(
            UUID organization,
            Actor owner,
            UUID site,
            List<UUID> teamIds,
            FieldMode nameField,
            FieldMode emailField,
            FieldMode rutField) {
        return TenantContext.callAs(organization, () -> {
            ChannelView created = structure.createChannel(owner, site);
            return structure.updateChannel(
                    owner,
                    created.id(),
                    new ChannelSettings(
                            "Chat de la tienda",
                            "Hola, ¿en qué te ayudamos?",
                            nameField,
                            emailField,
                            rutField,
                            List.of(ALLOWED_ORIGIN),
                            true,
                            teamIds));
        });
    }

    /** Gives an agent access to an area, on one site or on every site of its company (null). */
    public void grant(UUID organization, MemberView agent, UUID team, UUID site) {
        TenantContext.runAs(
                organization,
                () -> administration.replaceTeamAccess(
                        Actor.platform(organization), agent.id(), List.of(new TeamAccessEntry(team, site))));
    }

    public void setChannelEnabled(UUID organization, UUID channel, boolean enabled) {
        TenantContext.runAs(
                organization,
                () -> jdbc.sql("UPDATE channel SET enabled = ? WHERE id = ?")
                        .params(enabled, channel)
                        .update());
    }

    public void suspend(UUID organization) {
        organizations.suspend(organization);
    }

    public void reactivate(UUID organization) {
        organizations.reactivate(organization);
    }

    /** One value read as the organization (RLS applies). */
    public <T> T read(UUID organization, String sql, Class<T> type, Object... params) {
        return TenantContext.callAs(
                organization, () -> jdbc.sql(sql).params(params).query(type).single());
    }

    /** Runs a statement as the organization (RLS applies). */
    public int write(UUID organization, String sql, Object... params) {
        return TenantContext.callAs(
                organization, () -> jdbc.sql(sql).params(params).update());
    }

    /**
     * A JSON object from alternating keys and values: strings are escaped, null becomes null, numbers and booleans are
     * written as they are.
     */
    public static String json(Object... keysAndValues) {
        StringBuilder out = new StringBuilder("{");
        for (int i = 0; i < keysAndValues.length; i += 2) {
            if (i > 0) {
                out.append(',');
            }
            out.append(quote(String.valueOf(keysAndValues[i]))).append(':');
            Object value = keysAndValues[i + 1];
            if (value == null) {
                out.append("null");
            } else if (value instanceof Number || value instanceof Boolean) {
                out.append(value);
            } else {
                out.append(quote(value.toString()));
            }
        }
        return out.append('}').toString();
    }

    private static String quote(String text) {
        return "\""
                + text.replace("\\", "\\\\")
                        .replace("\"", "\\\"")
                        .replace("\n", "\\n")
                        .replace("\r", "\\r")
                        .replace("\t", "\\t")
                + "\"";
    }
}
