package cl.relay.support;

import cl.relay.conversations.AssistantGate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Wraps the assistant module's real gate in every test context: it answers like the real one unless a test forced an
 * assistant with {@link #attendWith}. The context is shared, so tests that force it call {@link #reset()} before and
 * after.
 */
public class FakeAssistantGate implements AssistantGate {

    private final AssistantGate real;
    private volatile @Nullable String forced;

    FakeAssistantGate(AssistantGate real) {
        this.real = real;
    }

    /** The assistant attends every area of every site, under this name, until {@link #reset()}. */
    public void attendWith(String name) {
        this.forced = name;
    }

    /** Back to the real gate (which attends only where a site's assistant is set up). */
    public void reset() {
        this.forced = null;
    }

    @Override
    public @Nullable String attending(UUID organizationId, UUID siteId, UUID teamId) {
        String name = forced;
        return name != null ? name : real.attending(organizationId, siteId, teamId);
    }
}
