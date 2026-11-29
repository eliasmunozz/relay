package cl.relay.members.internal;

import cl.relay.members.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every lookup names the organization: RLS also lets a user read their own rows in other organizations. */
public interface MemberRepository extends JpaRepository<Member, UUID> {

    Optional<Member> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Optional<Member> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    boolean existsByOrganizationIdAndRole(UUID organizationId, Role role);
}
