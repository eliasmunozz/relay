package cl.relay.support;

import cl.relay.members.Actor;
import cl.relay.members.MemberView;
import cl.relay.members.Role;
import cl.relay.tenancy.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Conversations written straight to the tables, for tests that read them afterwards (analysis, reports) and do not care
 * how they were created. Lines are "C:text" (contact), "M:text" (the owner) or "S:text" (system note).
 */
public final class ConversationRows {

    /** An organization with an owner and one area on one site with a web chat. */
    public record Scene(UUID organization, MemberView owner, UUID team, UUID site, UUID channel) {}

    private final ConversationFixtures fixtures;
    private final JdbcClient jdbc;

    public ConversationRows(ConversationFixtures fixtures, JdbcClient jdbc) {
        this.fixtures = fixtures;
        this.jdbc = jdbc;
    }

    public Scene scene() {
        UUID organization = fixtures.organization();
        MemberView owner = fixtures.member(organization, Role.OWNER);
        Actor actor = ConversationFixtures.actorOf(organization, owner);
        UUID company = fixtures.company(organization);
        UUID team = fixtures.team(organization, actor, company, "Ventas");
        UUID site = fixtures.site(organization, actor, company, "Tienda").id();
        UUID channel = fixtures.channel(organization, actor, site, java.util.List.of(team))
                .id();
        return new Scene(organization, owner, team, site, channel);
    }

    /** A conversation in the given status (WAITING, ASSIGNED to the owner, or CLOSED) with these lines in order. */
    public UUID conversation(Scene scene, String status, String... lines) {
        return TenantContext.callAs(scene.organization(), () -> {
            UUID contact = jdbc.sql("INSERT INTO contact (organization_id, name) VALUES (?, 'Cliente') RETURNING id")
                    .param(scene.organization())
                    .query(UUID.class)
                    .single();
            UUID conversation = jdbc.sql("""
                            INSERT INTO conversation (organization_id, channel_id, site_id, team_id, contact_id, status,
                                                      assigned_member_id, closed_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, CASE WHEN ? = 'CLOSED' THEN now() END)
                            RETURNING id
                            """)
                    .params(
                            scene.organization(),
                            scene.channel(),
                            scene.site(),
                            scene.team(),
                            contact,
                            status,
                            status.equals("WAITING") ? null : scene.owner().id(),
                            status)
                    .query(UUID.class)
                    .single();
            for (String line : lines) {
                addMessage(scene, conversation, line);
            }
            return conversation;
        });
    }

    public void addMessage(Scene scene, UUID conversation, String line) {
        String type = switch (line.charAt(0)) {
            case 'C' -> "CONTACT";
            case 'M' -> "MEMBER";
            default -> "SYSTEM";
        };
        TenantContext.runAs(
                scene.organization(),
                () -> jdbc.sql("""
                        INSERT INTO message (organization_id, conversation_id, sender_type, sender_member_id, body)
                        VALUES (?, ?, ?, ?, ?)
                        """)
                        .params(
                                scene.organization(),
                                conversation,
                                type,
                                type.equals("MEMBER") ? scene.owner().id() : null,
                                line.substring(2))
                        .update());
    }

    public void setStatus(Scene scene, UUID conversation, String status) {
        TenantContext.runAs(
                scene.organization(),
                () -> jdbc.sql("""
                        UPDATE conversation SET status = ?, closed_at = CASE WHEN ? = 'CLOSED' THEN now() END,
                            assigned_member_id = CASE WHEN ? = 'WAITING' THEN NULL ELSE ?::uuid END
                        WHERE id = ?
                        """)
                        .params(status, status, status, scene.owner().id(), conversation)
                        .update());
    }
}
