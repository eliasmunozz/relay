package cl.relay.structure.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChannelRepository extends JpaRepository<Channel, UUID> {

    Optional<Channel> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<Channel> findByOrganizationId(UUID organizationId);

    Optional<Channel> findByOrganizationIdAndSiteId(UUID organizationId, UUID siteId);

    boolean existsByOrganizationIdAndSiteId(UUID organizationId, UUID siteId);
}
