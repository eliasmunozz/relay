package cl.relay.members;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MemberView(
        UUID id,
        UUID userId,
        String name,
        String email,
        Role role,
        MemberStatus status,
        Instant createdAt,
        List<TeamAccessEntry> teamAccess) {}
