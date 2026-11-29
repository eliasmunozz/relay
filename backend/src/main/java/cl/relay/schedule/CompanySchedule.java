package cl.relay.schedule;

import java.util.List;
import java.util.UUID;

/** Everything the hours page shows for a company. */
public record CompanySchedule(String timeZone, List<Holiday> holidays, List<TeamHours> teams) {

    public record TeamHours(UUID teamId, String teamName, List<HoursRange> ranges) {}
}
