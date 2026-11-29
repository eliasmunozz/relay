package cl.relay.realtime;

import java.util.Set;
import java.util.UUID;

/** Who is connected to the panel right now: members with an open panel socket (this server). */
public interface Presence {

    Set<UUID> onlineMembers();
}
