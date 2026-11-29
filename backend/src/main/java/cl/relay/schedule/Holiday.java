package cl.relay.schedule;

import java.time.LocalDate;
import java.util.UUID;

public record Holiday(UUID id, LocalDate day, String name) {}
