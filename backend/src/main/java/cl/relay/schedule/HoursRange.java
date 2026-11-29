package cl.relay.schedule;

import java.time.LocalTime;

/** One weekly range of an area, local to the company's time zone. {@code weekday}: ISO, 1 = Monday. */
public record HoursRange(int weekday, LocalTime opens, LocalTime closes) {}
