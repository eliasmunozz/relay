package cl.relay.insights;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A category conversations are classified into; the description helps the model choose it. */
public record InsightCategory(
        UUID id, String name, @Nullable String description) {}
