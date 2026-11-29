package cl.relay.web.internal;

import cl.relay.web.CspNonceFilter;
import cl.relay.web.Host;
import cl.relay.web.HostProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.util.UrlPathHelper;

/**
 * Serves the Angular app of each host from {@code classpath:static/<app>/}: files with a content hash are cached for a
 * year, everything else is revalidated, and any other route gets {@code index.html} (client side routing) with the
 * response's CSP nonce. API and WebSocket paths never fall back to the app. The widget host only gets its files: its
 * one page is the iframe document, served per channel by the widget module.
 */
@Controller
class SpaController {

    static final String NONCE_PLACEHOLDER = "__CSP_NONCE__";

    /** Angular's output names: {@code main-AB12CD34.js}, {@code styles-…css}, {@code media/inter-…woff2}. */
    private static final Pattern HASHED = Pattern.compile(".*-[A-Z0-9]{8}\\.[a-z0-9]+$");

    private static final UrlPathHelper PATHS = new UrlPathHelper();

    private final HostProperties hosts;
    private final Map<Host, String> indexTemplates = new ConcurrentHashMap<>();

    SpaController(HostProperties hosts) {
        this.hosts = hosts;
    }

    @GetMapping("/**")
    ResponseEntity<?> serve(HttpServletRequest request) {
        Optional<Host> host = hosts.resolve(request.getServerName());
        String path = PATHS.getPathWithinApplication(request);
        if (host.isEmpty() || isReserved(path) || path.contains("..") || path.contains("\\")) {
            return ResponseEntity.notFound().build();
        }
        boolean widget = host.get() == Host.WIDGET;
        String base = "static/" + host.get().staticDir();
        if (!path.endsWith("/") && !(widget && path.equals("/index.html"))) {
            Resource file = new ClassPathResource(base + path);
            if (file.isReadable()) {
                return asset(file, path);
            }
            if (lastSegment(path).contains(".")) {
                return ResponseEntity.notFound().build(); // a missing asset, not a route
            }
        }
        if (widget) {
            return ResponseEntity.notFound().build();
        }
        return index(host.get(), base, (String) request.getAttribute(CspNonceFilter.NONCE_ATTRIBUTE));
    }

    private ResponseEntity<Resource> asset(Resource file, String path) {
        CacheControl cache = HASHED.matcher(path).matches()
                ? CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable()
                : CacheControl.noCache();
        MediaType type = MediaTypeFactory.getMediaType(file).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok().cacheControl(cache).contentType(type).body(file);
    }

    private ResponseEntity<String> index(Host host, String base, String nonce) {
        String template = indexTemplates.computeIfAbsent(host, h -> read(new ClassPathResource(base + "/index.html")));
        if (template == null || nonce == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(template.replace(NONCE_PLACEHOLDER, nonce));
    }

    private static boolean isReserved(String path) {
        return path.equals("/api") || path.startsWith("/api/") || path.equals("/ws") || path.startsWith("/ws/");
    }

    private static String lastSegment(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** @return the file's content, or null while the app has not been built (backend only builds) */
    private static String read(Resource resource) {
        if (!resource.isReadable()) {
            return null;
        }
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
