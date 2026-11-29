package cl.relay.members.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "team_access")
public class TeamAccess {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private UUID memberId;

    @Column(name = "team_id", nullable = false, updatable = false)
    private UUID teamId;

    @Column(name = "site_id", updatable = false)
    private UUID siteId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TeamAccess() {}

    public TeamAccess(UUID organizationId, UUID memberId, UUID teamId, UUID siteId) {
        this.organizationId = organizationId;
        this.memberId = memberId;
        this.teamId = teamId;
        this.siteId = siteId;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
