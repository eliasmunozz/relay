package cl.relay.schedule;

import cl.relay.members.Actor;
import cl.relay.members.MemberActionForbiddenException;
import cl.relay.members.Role;
import cl.relay.schedule.CompanySchedule.TeamHours;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hours per area, holidays and time zone per company. Runs with the organization bound; owners and admins change
 * them, and whether an area is in hours is asked by the widget.
 */
@Service
public class OpeningHours {

    static final int MAX_RANGES_PER_DAY = 6;
    /** A close at this time or later means "until midnight". */
    private static final LocalTime END_OF_DAY = LocalTime.of(23, 59);

    private final JdbcClient jdbc;

    OpeningHours(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public CompanySchedule schedule(Actor actor, UUID companyId) {
        requireManager(actor);
        String zone = jdbc.sql("SELECT time_zone FROM company WHERE organization_id = ? AND id = ?")
                .params(actor.organizationId(), companyId)
                .query(String.class)
                .optional()
                .orElseThrow(ScheduleNotFoundException::new);
        List<Holiday> holidays = jdbc.sql(
                        "SELECT id, day, name FROM holiday WHERE organization_id = ? AND company_id = ? ORDER BY day")
                .params(actor.organizationId(), companyId)
                .query((rs, row) -> new Holiday(
                        rs.getObject("id", UUID.class), rs.getObject("day", LocalDate.class), rs.getString("name")))
                .list();
        Map<UUID, TeamHours> teams = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT t.id, t.name, h.weekday, h.opens, h.closes
                        FROM team t LEFT JOIN team_hours h ON h.team_id = t.id
                        WHERE t.organization_id = ? AND t.company_id = ?
                        ORDER BY lower(t.name), t.id, h.weekday, h.opens
                        """).params(actor.organizationId(), companyId).query(rs -> {
            UUID id = rs.getObject("id", UUID.class);
            String name = rs.getString("name");
            TeamHours team = teams.computeIfAbsent(id, k -> new TeamHours(k, name, new ArrayList<>()));
            if (rs.getObject("weekday") != null) {
                team.ranges()
                        .add(new HoursRange(
                                rs.getInt("weekday"),
                                rs.getObject("opens", LocalTime.class),
                                rs.getObject("closes", LocalTime.class)));
            }
        });
        return new CompanySchedule(zone, holidays, List.copyOf(teams.values()));
    }

    /** Replaces the weekly ranges of an area. An empty list means the area attends at any time. */
    @Transactional
    public List<HoursRange> replaceHours(Actor actor, UUID teamId, @Nullable List<HoursRange> ranges) {
        requireManager(actor);
        requireTeam(actor.organizationId(), teamId);
        // Two managers saving the same area at once must not end up with both sets of ranges
        jdbc.sql("SELECT id FROM team WHERE organization_id = ? AND id = ? FOR UPDATE")
                .params(actor.organizationId(), teamId)
                .query(UUID.class)
                .single();
        List<HoursRange> clean = validate(ranges == null ? List.of() : ranges);
        jdbc.sql("DELETE FROM team_hours WHERE organization_id = ? AND team_id = ?")
                .params(actor.organizationId(), teamId)
                .update();
        for (HoursRange range : clean) {
            jdbc.sql("INSERT INTO team_hours (organization_id, team_id, weekday, opens, closes) VALUES (?, ?, ?, ?, ?)")
                    .params(actor.organizationId(), teamId, range.weekday(), range.opens(), range.closes())
                    .update();
        }
        return clean;
    }

    @Transactional
    public Holiday addHoliday(Actor actor, UUID companyId, @Nullable LocalDate day, @Nullable String name) {
        requireManager(actor);
        requireCompany(actor.organizationId(), companyId);
        Map<String, String> errors = new LinkedHashMap<>();
        String cleanName = name == null ? "" : name.strip();
        if (day == null) {
            errors.put("day", "Elige el día.");
        }
        if (cleanName.isEmpty()) {
            errors.put("name", "Escribe el nombre del feriado.");
        } else if (cleanName.length() > 120) {
            errors.put("name", "Usa como máximo 120 caracteres.");
        }
        if (!errors.isEmpty()) {
            throw new InvalidScheduleException(errors);
        }
        try {
            UUID id = jdbc.sql(
                            "INSERT INTO holiday (organization_id, company_id, day, name) VALUES (?, ?, ?, ?) RETURNING id")
                    .params(actor.organizationId(), companyId, day, cleanName)
                    .query(UUID.class)
                    .single();
            return new Holiday(id, day, cleanName);
        } catch (DuplicateKeyException e) {
            throw new InvalidScheduleException(Map.of("day", "Ya hay un feriado ese día."));
        }
    }

    @Transactional
    public void deleteHoliday(Actor actor, UUID holidayId) {
        requireManager(actor);
        int deleted = jdbc.sql("DELETE FROM holiday WHERE organization_id = ? AND id = ?")
                .params(actor.organizationId(), holidayId)
                .update();
        if (deleted == 0) {
            throw new ScheduleNotFoundException();
        }
    }

    @Transactional
    public String setTimeZone(Actor actor, UUID companyId, @Nullable String timeZone) {
        requireManager(actor);
        String zone = timeZone == null ? "" : timeZone.strip();
        if (!ZoneId.getAvailableZoneIds().contains(zone)) {
            throw new InvalidScheduleException(Map.of("timeZone", "Elige una zona horaria de la lista."));
        }
        int updated = jdbc.sql("UPDATE company SET time_zone = ? WHERE organization_id = ? AND id = ?")
                .params(zone, actor.organizationId(), companyId)
                .update();
        if (updated == 0) {
            throw new ScheduleNotFoundException();
        }
        return zone;
    }

    /**
     * Whether the area attends at {@code now}: not a holiday of its company and inside one of its ranges (an area
     * without ranges always attends). Runs with the organization bound.
     */
    @Transactional(readOnly = true)
    public boolean inHours(UUID organizationId, UUID teamId, Instant now) {
        record Zone(UUID companyId, String timeZone) {}
        Zone zone = jdbc.sql("""
                        SELECT c.id, c.time_zone FROM team t JOIN company c ON c.id = t.company_id
                        WHERE t.organization_id = ? AND t.id = ?
                        """)
                .params(organizationId, teamId)
                .query((rs, row) -> new Zone(rs.getObject("id", UUID.class), rs.getString("time_zone")))
                .optional()
                .orElseThrow(ScheduleNotFoundException::new);
        ZonedDateTime local = now.atZone(ZoneId.of(zone.timeZone()));
        boolean holiday = jdbc.sql(
                        "SELECT EXISTS (SELECT 1 FROM holiday WHERE organization_id = ? AND company_id = ? AND day = ?)")
                .params(organizationId, zone.companyId(), local.toLocalDate())
                .query(Boolean.class)
                .single();
        if (holiday) {
            return false;
        }
        List<HoursRange> ranges = jdbc.sql(
                        "SELECT weekday, opens, closes FROM team_hours WHERE organization_id = ? AND team_id = ?")
                .params(organizationId, teamId)
                .query((rs, row) -> new HoursRange(
                        rs.getInt("weekday"),
                        rs.getObject("opens", LocalTime.class),
                        rs.getObject("closes", LocalTime.class)))
                .list();
        return attends(ranges, local);
    }

    /**
     * No ranges: always. Otherwise the local time falls in a range of that weekday (opens inclusive, closes not). A range
     * that closes at 23:59 or later runs until midnight, since the panel cannot write 24:00.
     */
    static boolean attends(List<HoursRange> ranges, ZonedDateTime local) {
        if (ranges.isEmpty()) {
            return true;
        }
        int weekday = local.getDayOfWeek().getValue();
        LocalTime time = local.toLocalTime();
        return ranges.stream()
                .anyMatch(r -> r.weekday() == weekday
                        && !time.isBefore(r.opens())
                        && (time.isBefore(r.closes()) || !r.closes().isBefore(END_OF_DAY)));
    }

    /** Sorted ranges, or the errors: weekday 1-7, opens before closes, no overlaps, at most 6 per day. */
    static List<HoursRange> validate(List<HoursRange> ranges) {
        for (HoursRange range : ranges) {
            if (range == null || range.opens() == null || range.closes() == null) {
                throw new InvalidScheduleException(Map.of("ranges", "Completa la hora de inicio y de término."));
            }
            if (range.weekday() < 1 || range.weekday() > 7) {
                throw new InvalidScheduleException(Map.of("ranges", "Elige un día de la semana."));
            }
            if (!range.closes().isAfter(range.opens())) {
                throw new InvalidScheduleException(
                        Map.of("ranges", "La hora de término debe ser posterior a la de inicio."));
            }
        }
        List<HoursRange> sorted = ranges.stream()
                .sorted(Comparator.comparingInt(HoursRange::weekday).thenComparing(HoursRange::opens))
                .toList();
        Map<Integer, List<HoursRange>> byDay = sorted.stream().collect(Collectors.groupingBy(HoursRange::weekday));
        for (List<HoursRange> day : byDay.values()) {
            if (day.size() > MAX_RANGES_PER_DAY) {
                throw new InvalidScheduleException(Map.of("ranges", "Usa como máximo 6 tramos por día."));
            }
            for (int i = 1; i < day.size(); i++) {
                if (day.get(i).opens().isBefore(day.get(i - 1).closes())) {
                    throw new InvalidScheduleException(
                            Map.of("ranges", "Los tramos de un mismo día no pueden cruzarse."));
                }
            }
        }
        return sorted;
    }

    private void requireTeam(UUID organizationId, UUID teamId) {
        boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM team WHERE organization_id = ? AND id = ?)")
                .params(organizationId, teamId)
                .query(Boolean.class)
                .single();
        if (!exists) {
            throw new ScheduleNotFoundException();
        }
    }

    private void requireCompany(UUID organizationId, UUID companyId) {
        boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM company WHERE organization_id = ? AND id = ?)")
                .params(organizationId, companyId)
                .query(Boolean.class)
                .single();
        if (!exists) {
            throw new ScheduleNotFoundException();
        }
    }

    private static void requireManager(Actor actor) {
        if (actor.role() == Role.AGENT) {
            throw new MemberActionForbiddenException("Only owners and admins manage the hours");
        }
    }
}
