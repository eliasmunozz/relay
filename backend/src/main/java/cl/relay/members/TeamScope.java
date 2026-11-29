package cl.relay.members;

import java.util.List;
import java.util.UUID;

/** The areas a member works in: owners and admins see every area; agents only their entries. */
public record TeamScope(boolean allTeams, List<TeamAccessEntry> entries) {

    public boolean includes(UUID teamId, UUID siteId) {
        return allTeams
                || entries.stream()
                        .anyMatch(entry -> entry.teamId().equals(teamId)
                                && (entry.siteId() == null || entry.siteId().equals(siteId)));
    }
}
