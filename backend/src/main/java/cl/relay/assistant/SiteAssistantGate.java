package cl.relay.assistant;

import cl.relay.ai.AiService;
import cl.relay.conversations.AssistantGate;
import cl.relay.conversations.Inbox;
import cl.relay.realtime.Presence;
import cl.relay.schedule.OpeningHours;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Whether the site's assistant takes a new conversation of an area now: it is enabled with instructions, the area is
 * one it attends, AI can be used for the organization, and its mode allows it at this moment. Reads only, with the
 * organization it is given; it opens no transaction of its own (the callers may hold one).
 */
@Component
class SiteAssistantGate implements AssistantGate {

    private final JdbcClient jdbc;
    private final AiService ai;
    private final OpeningHours hours;
    private final Inbox inbox;
    /** Looked up when needed: the socket side depends on the conversations, which depend on this gate. */
    private final ObjectProvider<Presence> presence;

    private final Clock clock;

    SiteAssistantGate(
            JdbcClient jdbc,
            AiService ai,
            OpeningHours hours,
            Inbox inbox,
            ObjectProvider<Presence> presence,
            Clock clock) {
        this.jdbc = jdbc;
        this.ai = ai;
        this.hours = hours;
        this.inbox = inbox;
        this.presence = presence;
        this.clock = clock;
    }

    @Override
    public @Nullable String attending(UUID organizationId, UUID siteId, UUID teamId) {
        record Config(String name, String mode) {}
        Config config = jdbc.sql("""
                        SELECT name, mode FROM ai_assistant
                        WHERE organization_id = ? AND site_id = ? AND enabled AND btrim(instructions) <> ''
                          AND (cardinality(team_ids) = 0 OR ? = ANY (team_ids))
                        """)
                .params(organizationId, siteId, teamId)
                .query((rs, row) -> new Config(rs.getString("name"), rs.getString("mode")))
                .optional()
                .orElse(null);
        if (config == null || !ai.status(organizationId).available()) {
            return null;
        }
        boolean attends = switch (AssistantMode.valueOf(config.mode())) {
            case ALWAYS -> true;
            case OUTSIDE_HOURS -> !inHours(organizationId, teamId);
            case NO_AGENTS -> !inHours(organizationId, teamId) || !someoneCanTake(organizationId, siteId, teamId);
        };
        return attends ? config.name() : null;
    }

    private boolean inHours(UUID organizationId, UUID teamId) {
        return hours.inHours(organizationId, teamId, clock.instant());
    }

    /** Someone connected to the panel may take this area's conversations on this site (as the widget decides). */
    private boolean someoneCanTake(UUID organizationId, UUID siteId, UUID teamId) {
        Set<UUID> online = presence.getObject().onlineMembers();
        return !online.isEmpty()
                && inbox.queueMembers(organizationId, teamId, siteId).stream().anyMatch(online::contains);
    }
}
