package cl.relay.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;

/** Problem responses (RFC 9457) shared by the panel and platform APIs. Titles and details are shown to the user. */
public final class Problems {

    private Problems() {}

    public static ResponseEntity<ProblemDetail> of(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return ResponseEntity.status(status).body(problem);
    }

    /** 400 with one message per field ({@code errors}), the one the form shows next to it. */
    public static ResponseEntity<ProblemDetail> invalid(Map<String, String> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Revisa los datos marcados.");
        problem.setTitle("Datos inválidos");
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    public static ResponseEntity<ProblemDetail> invalid(String field, String message) {
        return invalid(Map.of(field, message));
    }

    /** A blank field also breaks its pattern and size rules, in no fixed order: "missing" wins over those. */
    public static ResponseEntity<ProblemDetail> invalid(MethodArgumentNotValidException e) {
        Map<String, String> errors = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(error -> {
            if ("NotBlank".equals(error.getCode()) || "NotNull".equals(error.getCode())) {
                errors.put(error.getField(), error.getDefaultMessage());
            } else {
                errors.putIfAbsent(error.getField(), error.getDefaultMessage());
            }
        });
        return invalid(errors);
    }
}
