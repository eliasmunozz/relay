package cl.relay.members;

import java.time.Instant;
import java.util.UUID;

public record InvitationView(UUID id, String email, Role role, Instant expiresAt, Instant createdAt) {}
