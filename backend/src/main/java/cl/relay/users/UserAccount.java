package cl.relay.users;

import java.util.UUID;

public record UserAccount(UUID id, String email, String name, boolean mustChangePassword) {}
