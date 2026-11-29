package cl.relay.structure.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every lookup names the organization: RLS alone would also do, but the explicit filter reads the same everywhere. */
public interface CompanyRepository extends JpaRepository<Company, UUID> {

    Optional<Company> findByOrganizationIdAndId(UUID organizationId, UUID id);

    List<Company> findByOrganizationId(UUID organizationId);

    long countByOrganizationId(UUID organizationId);

    boolean existsByOrganizationIdAndNameIgnoreCaseAndIdNot(UUID organizationId, String name, UUID id);
}
