package cl.relay.structure;

import java.util.UUID;

public record ChannelSummary(UUID id, String name, boolean enabled) {}
