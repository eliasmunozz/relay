package cl.relay.structure;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** The form has invalid fields: {@code errors} maps each field to the message the form shows next to it. */
public class StructureInvalidException extends RuntimeException {

    private final Map<String, String> errors;

    public StructureInvalidException(Map<String, String> errors) {
        super("Invalid structure: " + errors.keySet());
        this.errors = Collections.unmodifiableMap(new LinkedHashMap<>(errors));
    }

    public Map<String, String> errors() {
        return errors;
    }
}
