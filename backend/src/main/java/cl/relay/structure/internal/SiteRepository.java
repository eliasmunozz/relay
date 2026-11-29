package cl.relay.structure.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SiteRepository extends JpaRepository<Site, UUID> {

    Optional<Site> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<Site> findByOrganizationId(UUID organizationId);

    List<Site> findByOrganizationIdAndCompanyId(UUID organizationId, UUID companyId);

    boolean existsByOrganizationIdAndCompanyId(UUID organizationId, UUID companyId);

    boolean existsByOrganizationIdAndCompanyIdAndNameIgnoreCaseAndIdNot(
            UUID organizationId, UUID companyId, String name, UUID id);
}
