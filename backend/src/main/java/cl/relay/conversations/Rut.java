package cl.relay.conversations;

import java.util.Locale;
import java.util.Optional;

/** Chilean RUT: normalized to digits, hyphen and check digit ({@code 12345678-5}), validated with modulo 11. */
public final class Rut {

    private Rut() {}

    public static Optional<String> normalize(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String compact =
                input.replace(".", "").replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if (!compact.matches("[0-9]{2,9}[0-9K]")) {
            return Optional.empty();
        }
        String number = compact.substring(0, compact.length() - 1).replaceFirst("^0+(?=.)", "");
        char check = compact.charAt(compact.length() - 1);
        if (number.length() > 8 || checkDigit(number) != check) {
            return Optional.empty();
        }
        return Optional.of(number + "-" + check);
    }

    static char checkDigit(String number) {
        int sum = 0;
        int factor = 2;
        for (int i = number.length() - 1; i >= 0; i--) {
            sum += (number.charAt(i) - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int digit = 11 - (sum % 11);
        return digit == 11 ? '0' : digit == 10 ? 'K' : (char) ('0' + digit);
    }
}
