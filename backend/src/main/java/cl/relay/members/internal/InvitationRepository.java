package cl.relay.members.internal;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {

    List<Invitation> findByOrganizationIdAndAcceptedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            UUID organizationId, Instant now);

    Optional<Invitation> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Optional<Invitation> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitation i where i.tokenHash = :tokenHash")
    Optional<Invitation> lockByTokenHash(String tokenHash);

    /** A new invitation to the same email replaces the pending one (also an expired one: the unique index counts it). */
    @Modifying(flushAutomatically = true)
    @Query(
            "delete from Invitation i where i.organizationId = :organizationId and i.email = :email and i.acceptedAt is null")
    void deletePending(UUID organizationId, String email);
}
