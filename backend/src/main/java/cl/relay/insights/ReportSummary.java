package cl.relay.insights;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The numbers of a period: conversations started in it and what the analysis says about them.
 *
 * @param firstResponseMinutes median minutes from the visitor's first message to the first answer; null without data
 */
public record ReportSummary(
        LocalDate from,
        LocalDate to,
        long conversations,
        long closed,
        long analyzed,
        long resolved,
        @Nullable Double firstResponseMinutes,
        List<Count> categories,
        List<Week> weeks,
        List<Count> topics,
        List<Count> products,
        List<Count> sentiment,
        List<Count> kinds,
        List<Count> teams) {

    /** @param key a stable value (category id, enum name) when there is one */
    public record Count(@Nullable String key, String label, long count) {}

    public record Week(LocalDate start, long conversations) {}
}
