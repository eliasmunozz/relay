package cl.relay.panel.internal;

import cl.relay.members.Actor;
import cl.relay.members.Membership;
import cl.relay.schedule.CompanySchedule;
import cl.relay.schedule.Holiday;
import cl.relay.schedule.HoursRange;
import cl.relay.schedule.InvalidScheduleException;
import cl.relay.schedule.OpeningHours;
import cl.relay.schedule.ScheduleNotFoundException;
import cl.relay.web.Problems;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Hours of the areas, holidays and time zone of a company; owners and admins only (the chain allows no one else). */
@RestController
@RequestMapping("/api/panel")
class PanelScheduleController {

    record HoursRequest(@Nullable List<HoursRange> ranges) {}

    record HolidayRequest(@Nullable LocalDate day, @Nullable String name) {}

    record TimeZoneRequest(@Nullable String timeZone) {}

    record TimeZoneResponse(String timeZone) {}

    private final OpeningHours hours;

    PanelScheduleController(OpeningHours hours) {
        this.hours = hours;
    }

    @GetMapping("/companies/{id}/schedule")
    CompanySchedule schedule(@CurrentMember Membership member, @PathVariable UUID id) {
        return hours.schedule(Actor.of(member), id);
    }

    @PutMapping("/teams/{id}/hours")
    List<HoursRange> replaceHours(
            @CurrentMember Membership member, @PathVariable UUID id, @RequestBody HoursRequest request) {
        return hours.replaceHours(Actor.of(member), id, request.ranges());
    }

    @PostMapping("/companies/{id}/holidays")
    ResponseEntity<Holiday> addHoliday(
            @CurrentMember Membership member, @PathVariable UUID id, @RequestBody HolidayRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(hours.addHoliday(Actor.of(member), id, request.day(), request.name()));
    }

    @DeleteMapping("/holidays/{id}")
    ResponseEntity<Void> deleteHoliday(@CurrentMember Membership member, @PathVariable UUID id) {
        hours.deleteHoliday(Actor.of(member), id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/companies/{id}/time-zone")
    TimeZoneResponse setTimeZone(
            @CurrentMember Membership member, @PathVariable UUID id, @RequestBody TimeZoneRequest request) {
        return new TimeZoneResponse(hours.setTimeZone(Actor.of(member), id, request.timeZone()));
    }

    @ExceptionHandler(InvalidScheduleException.class)
    ResponseEntity<ProblemDetail> invalid(InvalidScheduleException e) {
        return Problems.invalid(e.errors());
    }

    @ExceptionHandler(ScheduleNotFoundException.class)
    ResponseEntity<ProblemDetail> notFound() {
        return Problems.of(HttpStatus.NOT_FOUND, "No existe", "No existe.");
    }
}
