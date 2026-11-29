package cl.relay.structure;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Origins that may embed a channel's widget: {@code https://host[:port]}, or {@code http://localhost} and
 * {@code http://<name>.localhost} (any name, or {@code *}) for testing. Stored lower case, without a trailing slash
 * or the default port.
 */
final class Origins {

    static final int MAX = 20;
    static final String INVALID = "Usa direcciones como https://tienda.cl, sin rutas.";

    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern ORIGIN = Pattern.compile("(?:https://" + LABEL + "(?:\\." + LABEL
            + ")*|http://(?:localhost|(?:\\*|" + LABEL + ")\\.localhost))(?::[0-9]{1,5})?");

    private Origins() {}

    /** The normalized origins in the order given, without repeats; invalid or too many is recorded on the form. */
    static List<String> normalize(Fields fields, @Nullable List<String> values) {
        if (values == null) {
            return List.of();
        }
        Set<String> origins = new LinkedHashSet<>();
        boolean valid = true;
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            String origin = normalize(value);
            if (origin == null) {
                valid = false;
            } else {
                origins.add(origin);
            }
        }
        if (!valid || origins.size() > MAX) {
            fields.reject("allowedOrigins", INVALID);
            return List.of();
        }
        return List.copyOf(origins);
    }

    /** The origin of a site's address (what a new channel allows), or none when it has no usable one. */
    static List<String> ofSiteUrl(@Nullable String url) {
        if (url == null) {
            return List.of();
        }
        try {
            URI uri = new URI(url);
            if (uri.getScheme() == null || uri.getHost() == null) {
                return List.of();
            }
            String origin = uri.getScheme() + "://" + uri.getHost() + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
            String normalized = normalize(origin);
            return normalized == null ? List.of() : List.of(normalized);
        } catch (URISyntaxException e) {
            return List.of();
        }
    }

    /** The origin in normal form, or null when it is not one of the allowed shapes. */
    private static @Nullable String normalize(String value) {
        String origin = value.strip().toLowerCase(Locale.ROOT);
        if (origin.endsWith("/")) {
            origin = origin.substring(0, origin.length() - 1);
        }
        if (!ORIGIN.matcher(origin).matches()) {
            return null;
        }
        boolean https = origin.startsWith("https://");
        int hostStart = origin.indexOf("//") + 2;
        int colon = origin.indexOf(':', hostStart);
        if (colon < 0) {
            return origin;
        }
        int port = Integer.parseInt(origin.substring(colon + 1));
        if (port < 1 || port > 65535) {
            return null;
        }
        if ((https && port == 443) || (!https && port == 80)) {
            return origin.substring(0, colon);
        }
        return origin;
    }
}
