package cl.relay.platform.internal;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface PlatformAdminRepository extends JpaRepository<PlatformAdmin, UUID> {

    Optional<PlatformAdmin> findByEmail(String email);

    /** Row lock for login: concurrent failed attempts must all count towards the lockout. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PlatformAdmin a where a.email = :email")
    Optional<PlatformAdmin> lockByEmail(String email);
}
