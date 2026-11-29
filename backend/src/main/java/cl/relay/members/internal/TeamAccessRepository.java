package cl.relay.members.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TeamAccessRepository extends JpaRepository<TeamAccess, UUID> {

    @Modifying
    @Query("delete from TeamAccess a where a.organizationId = :organizationId and a.memberId = :memberId")
    void deleteByMember(UUID organizationId, UUID memberId);
}
