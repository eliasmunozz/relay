package cl.relay.structure.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The areas a channel offers, in order (channel_team). Plain SQL: the rows have no entity of their own, and replacing
 * the list in one go is simpler than merging it. Runs in the caller's transaction.
 */
@Component
public class ChannelTeams {

    private final JdbcClient jdbc;

    ChannelTeams(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<UUID> teamIds(UUID organizationId, UUID channelId) {
        return jdbc.sql("SELECT team_id FROM channel_team "
                        + "WHERE organization_id = ? AND channel_id = ? ORDER BY position")
                .params(organizationId, channelId)
                .query(UUID.class)
                .list();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void replace(UUID organizationId, UUID channelId, List<UUID> teamIds) {
        jdbc.sql("DELETE FROM channel_team WHERE organization_id = ? AND channel_id = ?")
                .params(organizationId, channelId)
                .update();
        for (int position = 0; position < teamIds.size(); position++) {
            jdbc.sql("INSERT INTO channel_team (organization_id, channel_id, team_id, position) VALUES (?, ?, ?, ?)")
                    .params(organizationId, channelId, teamIds.get(position), position)
                    .update();
        }
    }
}
