package cl.relay.insights;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A written report drafted by the model. */
public record InsightReport(
        UUID id,
        LocalDate from,
        LocalDate to,
        String scopeLabel,
        long conversations,
        long analyzed,
        String headline,
        List<Finding> findings,
        List<String> recommendations,
        @Nullable String createdBy,
        Instant createdAt) {

    public record Finding(String title, String detail) {}
}
