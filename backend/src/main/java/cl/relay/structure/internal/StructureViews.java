package cl.relay.structure.internal;

import cl.relay.structure.ChannelSummary;
import cl.relay.structure.ChannelView;
import cl.relay.structure.CompanyView;
import cl.relay.structure.SiteView;
import cl.relay.structure.TeamView;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Builds the views the panel gets from the entities. The loading happens in the services, this only maps. */
@Component
public class StructureViews {

    /** Names compare without case, then by id, so the order is the same on every read. */
    public static final Comparator<Company> COMPANIES =
            Comparator.comparing(Company::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Company::id);

    public static final Comparator<Site> SITES =
            Comparator.comparing(Site::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Site::id);
    public static final Comparator<Team> TEAMS =
            Comparator.comparing(Team::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Team::id);

    private final String widgetBaseUrl;

    StructureViews(@Value("${relay.widget.base-url}") String widgetBaseUrl) {
        this.widgetBaseUrl = widgetBaseUrl;
    }

    public CompanyView company(Company company, List<SiteView> sites, List<TeamView> teams) {
        return new CompanyView(company.id(), company.name(), sites, teams);
    }

    public SiteView site(Site site, @Nullable ChannelSummary channel) {
        return new SiteView(site.id(), site.name(), site.url(), channel);
    }

    public TeamView team(Team team) {
        return new TeamView(team.id(), team.name());
    }

    public ChannelSummary channelSummary(Channel channel) {
        return new ChannelSummary(channel.id(), channel.name(), channel.enabled());
    }

    public ChannelView channelView(Channel channel, UUID companyId, List<UUID> teamIds) {
        return new ChannelView(
                channel.id(),
                channel.siteId(),
                companyId,
                channel.name(),
                channel.publicKey(),
                channel.welcomeMessage(),
                channel.nameField(),
                channel.emailField(),
                channel.rutField(),
                channel.allowedOrigins(),
                channel.enabled(),
                teamIds,
                snippet(channel.publicKey()));
    }

    /** The one line the store pastes in its pages; the widget reads the channel from the key, nothing else. */
    private String snippet(String publicKey) {
        return "<script src=\"" + widgetBaseUrl + "/widget.js\" data-channel=\"" + publicKey + "\" async></script>";
    }
}
