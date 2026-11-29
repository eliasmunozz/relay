package cl.relay.insights;

import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Period (both days included, in the company's time zone) and optional site and area of a report. */
public record ReportFilter(
        LocalDate from,
        LocalDate to,
        @Nullable UUID siteId,
        @Nullable UUID teamId) {}
