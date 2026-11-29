package cl.relay.schedule;

import java.util.Map;

/** Field errors of a schedule change, with the Spanish messages the panel shows. */
public class InvalidScheduleException extends RuntimeException {

    private final Map<String, String> errors;

    public InvalidScheduleException(Map<String, String> errors) {
        super("Invalid schedule: " + errors.keySet());
        this.errors = Map.copyOf(errors);
    }

    public Map<String, String> errors() {
        return errors;
    }
}
