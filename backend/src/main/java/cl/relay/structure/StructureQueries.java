package cl.relay.structure;

import cl.relay.members.Membership;
import cl.relay.members.Memberships;
import cl.relay.members.Role;
import cl.relay.members.TeamAccessEntry;
import cl.relay.members.TeamScope;
import cl.relay.structure.internal.Channel;
import cl.relay.structure.internal.ChannelRepository;
import cl.relay.structure.internal.ChannelTeams;
import cl.relay.structure.internal.Company;
import cl.relay.structure.internal.CompanyRepository;
import cl.relay.structure.internal.Site;
import cl.relay.structure.internal.SiteRepository;
import cl.relay.structure.internal.StructureViews;
import cl.relay.structure.internal.Team;
import cl.relay.structure.internal.TeamRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The structure as one member sees it. Owners and admins see everything, channels included. An agent sees the areas
 * they have access to, the sites those accesses cover, and the companies where that is something; never a channel.
 */
@Service
public class StructureQueries {

    private final Memberships memberships;
    private final CompanyRepository companies;
    private final SiteRepository sites;
    private final TeamRepository teams;
    private final ChannelRepository channels;
    private final ChannelTeams channelTeams;
    private final StructureViews views;

    StructureQueries(
            Memberships memberships,
            CompanyRepository companies,
            SiteRepository sites,
            TeamRepository teams,
            ChannelRepository channels,
            ChannelTeams channelTeams,
            StructureViews views) {
        this.memberships = memberships;
        this.companies = companies;
        this.sites = sites;
        this.teams = teams;
        this.channels = channels;
        this.channelTeams = channelTeams;
        this.views = views;
    }

    /** Runs with the member's organization bound. */
    @Transactional(readOnly = true)
    public StructureView structure(Membership membership) {
        UUID organizationId = membership.organizationId();
        TeamScope scope = memberships.teamScope(membership);
        boolean manager = membership.role() != Role.AGENT;
        Map<UUID, List<Site>> sitesByCompany =
                sites.findByOrganizationId(organizationId).stream().collect(Collectors.groupingBy(Site::companyId));
        Map<UUID, List<Team>> teamsByCompany =
                teams.findByOrganizationId(organizationId).stream().collect(Collectors.groupingBy(Team::companyId));
        Map<UUID, ChannelSummary> summaries = manager
                ? channels.findByOrganizationId(organizationId).stream()
                        .collect(Collectors.toMap(Channel::siteId, views::channelSummary))
                : Map.of();

        List<CompanyView> result = new ArrayList<>();
        List<Company> companyList = companies.findByOrganizationId(organizationId).stream()
                .sorted(StructureViews.COMPANIES)
                .toList();
        for (Company company : companyList) {
            List<Team> companyTeams = teamsByCompany.getOrDefault(company.id(), List.of()).stream()
                    .sorted(StructureViews.TEAMS)
                    .filter(team -> teamVisible(scope, team.id()))
                    .toList();
            List<SiteView> companySites = sitesByCompany.getOrDefault(company.id(), List.of()).stream()
                    .sorted(StructureViews.SITES)
                    .filter(site ->
                            manager || companyTeams.stream().anyMatch(team -> scope.includes(team.id(), site.id())))
                    .map(site -> views.site(site, summaries.get(site.id())))
                    .toList();
            if (!manager && companySites.isEmpty() && companyTeams.isEmpty()) {
                continue;
            }
            List<TeamView> teamViews = companyTeams.stream().map(views::team).toList();
            result.add(views.company(company, companySites, teamViews));
        }
        return new StructureView(result);
    }

    /** One channel, for owners and admins. */
    @Transactional(readOnly = true)
    public ChannelView channel(Membership membership, UUID id) {
        Permissions.requireManager(membership.role());
        UUID organizationId = membership.organizationId();
        Channel channel =
                channels.findByOrganizationIdAndId(organizationId, id).orElseThrow(StructureNotFoundException::new);
        Site site = sites.findByOrganizationIdAndId(organizationId, channel.siteId())
                .orElseThrow(StructureNotFoundException::new);
        return views.channelView(channel, site.companyId(), channelTeams.teamIds(organizationId, id));
    }

    /** An area is visible with an entry on it, whatever the site of that entry. */
    private static boolean teamVisible(TeamScope scope, UUID teamId) {
        return scope.allTeams()
                || scope.entries().stream().map(TeamAccessEntry::teamId).anyMatch(teamId::equals);
    }
}
