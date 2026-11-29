package cl.relay.widget.internal;

import cl.relay.conversations.ChannelUnavailableException;
import cl.relay.conversations.WidgetConversations;
import cl.relay.web.CspNonceFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * The document the store's iframe opens: the widget app, framable only by the channel's allowed origins. Every other
 * widget response keeps {@code frame-ancestors 'none'}.
 */
@Controller
class WidgetDocumentController {

    static final String DOCUMENT = "/c/{publicKey}";

    private static final String NONCE_PLACEHOLDER = "__CSP_NONCE__";

    /** Same shape the panel accepts; checked again here because it goes into a response header. */
    private static final Pattern ORIGIN = Pattern.compile("^https?://[A-Za-z0-9*.-]+(:[0-9]{1,5})?$");

    private final WidgetConversations widget;
    private volatile String template;

    WidgetDocumentController(WidgetConversations widget) {
        this.widget = widget;
    }

    @GetMapping(DOCUMENT)
    ResponseEntity<String> document(
            @PathVariable String publicKey, HttpServletRequest request, HttpServletResponse response) {
        List<String> origins;
        try {
            origins = widget.channel(publicKey).allowedOrigins();
        } catch (ChannelUnavailableException e) {
            return ResponseEntity.notFound().build();
        }
        String html = template();
        String nonce = (String) request.getAttribute(CspNonceFilter.NONCE_ATTRIBUTE);
        if (html == null || nonce == null) {
            return ResponseEntity.notFound().build();
        }
        // Replaces the host's policy (two policies would both apply, and 'none' would win)
        response.setHeader("Content-Security-Policy", CspNonceFilter.widgetPolicy(nonce, frameAncestors(origins)));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html.replace(NONCE_PLACEHOLDER, nonce));
    }

    static String frameAncestors(List<String> origins) {
        String allowed =
                origins.stream().filter(o -> ORIGIN.matcher(o).matches()).collect(Collectors.joining(" "));
        return allowed.isEmpty() ? "'none'" : allowed;
    }

    /** @return the built widget's index.html, or null while the frontend has not been built */
    private String template() {
        String html = template;
        if (html == null) {
            ClassPathResource resource = new ClassPathResource("static/widget/index.html");
            if (!resource.isReadable()) {
                return null;
            }
            try {
                html = resource.getContentAsString(StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            template = html;
        }
        return html;
    }
}
