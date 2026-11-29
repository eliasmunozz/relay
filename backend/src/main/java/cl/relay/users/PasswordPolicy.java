package cl.relay.users;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Password rules, shared by every form that sets one. The messages are shown next to the field. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;
    public static final int MAX_LENGTH = 64;
    /** BCrypt only reads the first 72 bytes, and Spring Security refuses longer input. */
    static final int MAX_BYTES = 72;

    private PasswordPolicy() {}

    public static Optional<String> problem(String password) {
        if (password == null || password.isBlank()) {
            return Optional.of("Escribe la contraseña.");
        }
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            return Optional.of("Usa entre " + MIN_LENGTH + " y " + MAX_LENGTH + " caracteres.");
        }
        if (!fitsBcrypt(password)) {
            return Optional.of("Es demasiado larga: usa menos caracteres especiales.");
        }
        return Optional.empty();
    }

    /** Throws {@link InvalidFieldException} on {@code field} when the password breaks the rules. */
    public static void check(String field, String password) {
        problem(password).ifPresent(message -> {
            throw new InvalidFieldException(field, message);
        });
    }

    /** Whether a login attempt can be checked at all (longer input can never match a stored hash). */
    public static boolean fitsBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }
}
