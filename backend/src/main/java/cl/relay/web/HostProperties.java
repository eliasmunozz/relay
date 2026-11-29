package cl.relay.web;

import java.util.Locale;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Host names of each {@link Host} ({@code relay.hosts.*}). */
@ConfigurationProperties("relay.hosts")
public record HostProperties(String domain, String panel, String widget, String platform) {

    public Optional<Host> resolve(String serverName) {
        if (serverName == null) {
            return Optional.empty();
        }
        String name = serverName.toLowerCase(Locale.ROOT);
        if (name.equals(panel)) {
            return Optional.of(Host.PANEL);
        }
        if (name.equals(widget)) {
            return Optional.of(Host.WIDGET);
        }
        if (name.equals(platform)) {
            return Optional.of(Host.PLATFORM);
        }
        return Optional.empty();
    }

    public boolean is(Host host, String serverName) {
        return resolve(serverName).filter(host::equals).isPresent();
    }
}
