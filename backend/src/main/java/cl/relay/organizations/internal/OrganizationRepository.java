package cl.relay.organizations.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {

    boolean existsBySlug(String slug);

    List<Organization> findAllByOrderByCreatedAtDescIdDesc();
}
