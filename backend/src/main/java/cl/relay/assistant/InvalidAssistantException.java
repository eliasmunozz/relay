package cl.relay.assistant;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Field errors of the assistant's settings or of a test, with the Spanish messages the panel shows. */
public class InvalidAssistantException extends RuntimeException {

    private final Map<String, String> errors;

    public InvalidAssistantException(Map<String, String> errors) {
        super("Invalid assistant: " + errors.keySet());
        this.errors = Collections.unmodifiableMap(new LinkedHashMap<>(errors));
    }

    public Map<String, String> errors() {
        return errors;
    }
}
