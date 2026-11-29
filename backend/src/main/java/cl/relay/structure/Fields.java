package cl.relay.structure;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The form rules of the structure, with the messages the panel shows. Every rule is checked before failing, so one
 * answer names all the fields that are wrong.
 */
final class Fields {

    static final int NAME_MAX = 120;
    static final int WELCOME_MAX = 500;
    static final int URL_MAX = 300;

    private final Map<String, String> errors = new LinkedHashMap<>();

    /** The name, stripped, or null when it is invalid (the error is recorded). */
    @Nullable
    String name(@Nullable String value) {
        return required("name", value, NAME_MAX, "Escribe el nombre.");
    }

    /** A text that must be filled in, stripped; null when it is missing or too long (the error is recorded). */
    @Nullable
    String required(String field, @Nullable String value, int max, String missing) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            reject(field, missing);
            return null;
        }
        if (text.codePointCount(0, text.length()) > max) {
            reject(field, "Usa como máximo " + max + " caracteres.");
            return null;
        }
        return text;
    }

    /**
     * The store's address, optional: blank means none. It must be a full http or https address, without user info,
     * query or fragment; the scheme is stored in lower case, as the database check expects.
     */
    @Nullable
    String siteUrl(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String url = value.strip();
        if (url.codePointCount(0, url.length()) > URL_MAX) {
            reject("url", "Usa como máximo " + URL_MAX + " caracteres.");
            return null;
        }
        if (!isWebAddress(url)) {
            reject("url", "Escribe la dirección completa, como https://tienda.cl.");
            return null;
        }
        int schemeEnd = url.indexOf("://");
        return url.substring(0, schemeEnd).toLowerCase(Locale.ROOT) + url.substring(schemeEnd);
    }

    @Nullable
    FieldMode mode(String field, @Nullable FieldMode mode) {
        if (mode == null) {
            reject(field, "Elige una opción.");
        }
        return mode;
    }

    boolean flag(String field, @Nullable Boolean value) {
        if (value == null) {
            reject(field, "Elige una opción.");
            return false;
        }
        return value;
    }

    void reject(String field, String message) {
        errors.putIfAbsent(field, message);
    }

    void throwIfInvalid() {
        if (!errors.isEmpty()) {
            throw new StructureInvalidException(errors);
        }
    }

    private static boolean isWebAddress(String url) {
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            return scheme != null
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null
                    && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null
                    && uri.getRawFragment() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
