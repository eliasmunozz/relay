package cl.relay.widget.internal;

import cl.relay.conversations.Inbox;
import cl.relay.realtime.Presence;
import cl.relay.schedule.OpeningHours;
import cl.relay.tenancy.TenantContext;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Whether an area of a channel attends now: in hours (not a holiday) and with someone connected to the panel who may
 * take its conversations on that site. Outside hours or with nobody connected the visitor can still leave a message.
 */
@Component
class Availability {

    enum Status {
        AVAILABLE,
        NO_AGENTS,
        CLOSED
    }

    private final OpeningHours hours;
    private final Inbox inbox;
    private final Presence presence;
    private final Clock clock;

    Availability(OpeningHours hours, Inbox inbox, Presence presence, Clock clock) {
        this.hours = hours;
        this.inbox = inbox;
        this.presence = presence;
        this.clock = clock;
    }

    Status of(UUID organizationId, UUID teamId, UUID siteId) {
        return TenantContext.callAs(organizationId, () -> {
            if (!hours.inHours(organizationId, teamId, clock.instant())) {
                return Status.CLOSED;
            }
            Set<UUID> online = presence.onlineMembers();
            boolean someone = !online.isEmpty()
                    && inbox.queueMembers(organizationId, teamId, siteId).stream()
                            .anyMatch(online::contains);
            return someone ? Status.AVAILABLE : Status.NO_AGENTS;
        });
    }
}
