package cl.relay.structure.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamRepository extends JpaRepository<Team, UUID> {

    Optional<Team> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<Team> findByOrganizationId(UUID organizationId);

    List<Team> findByOrganizationIdAndCompanyId(UUID organizationId, UUID companyId);

    boolean existsByOrganizationIdAndCompanyId(UUID organizationId, UUID companyId);

    boolean existsByOrganizationIdAndCompanyIdAndNameIgnoreCaseAndIdNot(
            UUID organizationId, UUID companyId, String name, UUID id);
}
