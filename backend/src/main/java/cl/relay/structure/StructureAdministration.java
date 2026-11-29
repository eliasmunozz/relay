package cl.relay.structure;

import cl.relay.members.Actor;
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
import cl.relay.users.SecureTokens;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes to the structure, by an owner or an admin (a platform actor too). Every lookup names the organization; a
 * name is unique among its siblings (case aside), checked before the insert and again by the database. Each method
 * runs in one transaction with the actor's organization bound.
 */
@Service
public class StructureAdministration {

    static final String DEFAULT_WELCOME = "Hola, ¿con quién quieres hablar?";

    /** Matches no row: the "other than this one" check of a create. */
    private static final UUID NO_ID = new UUID(0L, 0L);
    /** SQLSTATE of a unique violation. */
    private static final String UNIQUE_VIOLATION = "23505";

    private final CompanyRepository companies;
    private final SiteRepository sites;
    private final TeamRepository teams;
    private final ChannelRepository channels;
    private final ChannelTeams channelTeams;
    private final StructureViews views;

    StructureAdministration(
            CompanyRepository companies,
            SiteRepository sites,
            TeamRepository teams,
            ChannelRepository channels,
            ChannelTeams channelTeams,
            StructureViews views) {
        this.companies = companies;
        this.sites = sites;
        this.teams = teams;
        this.channels = channels;
        this.channelTeams = channelTeams;
        this.views = views;
    }

    // Companies

    @Transactional
    public CompanyView createCompany(Actor actor, String name) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        String value = validName(name);
        if (companies.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(organizationId, value, NO_ID)) {
            throw companyNameTaken();
        }
        Company company = saveUnique(
                () -> companies.saveAndFlush(new Company(organizationId, value)),
                StructureAdministration::companyNameTaken);
        return companyView(organizationId, company);
    }

    @Transactional
    public CompanyView renameCompany(Actor actor, UUID id, String name) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Company company = findCompany(organizationId, id);
        String value = validName(name);
        if (companies.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(organizationId, value, id)) {
            throw companyNameTaken();
        }
        company.rename(value);
        saveUnique(() -> companies.saveAndFlush(company), StructureAdministration::companyNameTaken);
        return companyView(organizationId, company);
    }

    /** The only company of an organization stays; a company with sites or areas goes after them. */
    @Transactional
    public void deleteCompany(Actor actor, UUID id) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Company company = findCompany(organizationId, id);
        if (companies.countByOrganizationId(organizationId) <= 1) {
            throw new StructureConflictException("No se puede eliminar", "No puedes eliminar la única empresa.");
        }
        if (sites.existsByOrganizationIdAndCompanyId(organizationId, id)
                || teams.existsByOrganizationIdAndCompanyId(organizationId, id)) {
            throw new StructureConflictException("No se puede eliminar", "Primero elimina sus sitios y áreas.");
        }
        companies.delete(company);
    }

    // Sites

    @Transactional
    public SiteView createSite(Actor actor, UUID companyId, String name, @Nullable String url) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        findCompany(organizationId, companyId);
        Fields fields = new Fields();
        String value = fields.name(name);
        String siteUrl = fields.siteUrl(url);
        fields.throwIfInvalid();
        if (sites.existsByOrganizationIdAndCompanyIdAndNameIgnoreCaseAndIdNot(
                organizationId, companyId, value, NO_ID)) {
            throw siteNameTaken();
        }
        Site site = saveUnique(
                () -> sites.saveAndFlush(new Site(organizationId, companyId, value, siteUrl)),
                StructureAdministration::siteNameTaken);
        return views.site(site, null);
    }

    @Transactional
    public SiteView updateSite(Actor actor, UUID id, String name, @Nullable String url) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Site site = findSite(organizationId, id);
        Fields fields = new Fields();
        String value = fields.name(name);
        String siteUrl = fields.siteUrl(url);
        fields.throwIfInvalid();
        if (sites.existsByOrganizationIdAndCompanyIdAndNameIgnoreCaseAndIdNot(
                organizationId, site.companyId(), value, id)) {
            throw siteNameTaken();
        }
        site.change(value, siteUrl);
        saveUnique(() -> sites.saveAndFlush(site), StructureAdministration::siteNameTaken);
        return views.site(site, channelSummary(organizationId, id));
    }

    /** Its channel goes with it (the database cascades). */
    @Transactional
    public void deleteSite(Actor actor, UUID id) {
        Permissions.requireManager(actor.role());
        sites.delete(findSite(actor.organizationId(), id));
    }

    // Areas

    @Transactional
    public TeamView createTeam(Actor actor, UUID companyId, String name) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        findCompany(organizationId, companyId);
        String value = validName(name);
        if (teams.existsByOrganizationIdAndCompanyIdAndNameIgnoreCaseAndIdNot(
                organizationId, companyId, value, NO_ID)) {
            throw teamNameTaken();
        }
        Team team = saveUnique(
                () -> teams.saveAndFlush(new Team(organizationId, companyId, value)),
                StructureAdministration::teamNameTaken);
        return views.team(team);
    }

    @Transactional
    public TeamView updateTeam(Actor actor, UUID id, String name) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Team team = findTeam(organizationId, id);
        String value = validName(name);
        if (teams.existsByOrganizationIdAndCompanyIdAndNameIgnoreCaseAndIdNot(
                organizationId, team.companyId(), value, id)) {
            throw teamNameTaken();
        }
        team.rename(value);
        saveUnique(() -> teams.saveAndFlush(team), StructureAdministration::teamNameTaken);
        return views.team(team);
    }

    /** Agents' access to the area and its place in channels go with it (the database cascades). */
    @Transactional
    public void deleteTeam(Actor actor, UUID id) {
        Permissions.requireManager(actor.role());
        teams.delete(findTeam(actor.organizationId(), id));
    }

    // Channels

    /** A new web chat for a site: the site's name, the default welcome, and the origin of its address. */
    @Transactional
    public ChannelView createChannel(Actor actor, UUID siteId) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Site site = findSite(organizationId, siteId);
        if (channels.existsByOrganizationIdAndSiteId(organizationId, siteId)) {
            throw channelTaken();
        }
        Channel channel = new Channel(
                organizationId,
                siteId,
                site.name(),
                newPublicKey(),
                DEFAULT_WELCOME,
                FieldMode.OPTIONAL,
                FieldMode.REQUIRED,
                FieldMode.OPTIONAL,
                Origins.ofSiteUrl(site.url()),
                true);
        Channel saved = saveUnique(() -> channels.saveAndFlush(channel), StructureAdministration::channelTaken);
        return views.channelView(saved, site.companyId(), List.of());
    }

    /** Replaces every setting; the areas keep the order they were sent in. */
    @Transactional
    public ChannelView updateChannel(Actor actor, UUID id, ChannelSettings settings) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Channel channel = findChannel(organizationId, id);
        Site site = findSite(organizationId, channel.siteId());
        Fields fields = new Fields();
        String name = fields.required("name", settings.name(), Fields.NAME_MAX, "Escribe el nombre.");
        String welcome = fields.required(
                "welcomeMessage", settings.welcomeMessage(), Fields.WELCOME_MAX, "Escribe el mensaje de bienvenida.");
        FieldMode nameField = fields.mode("nameField", settings.nameField());
        FieldMode emailField = fields.mode("emailField", settings.emailField());
        FieldMode rutField = fields.mode("rutField", settings.rutField());
        List<String> origins = Origins.normalize(fields, settings.allowedOrigins());
        boolean enabled = fields.flag("enabled", settings.enabled());
        List<UUID> teamIds = settings.teamIds() == null
                ? List.of()
                : settings.teamIds().stream().distinct().toList();
        if (!teamsOfCompany(organizationId, site.companyId(), teamIds)) {
            fields.reject("teamIds", "Elige áreas de la misma empresa.");
        }
        fields.throwIfInvalid();
        channel.change(name, welcome, nameField, emailField, rutField, origins, enabled);
        channels.saveAndFlush(channel);
        channelTeams.replace(organizationId, id, teamIds);
        return views.channelView(channel, site.companyId(), teamIds);
    }

    /** A new key; the snippet with the old one stops working. */
    @Transactional
    public ChannelView rotateKey(Actor actor, UUID id) {
        Permissions.requireManager(actor.role());
        UUID organizationId = actor.organizationId();
        Channel channel = findChannel(organizationId, id);
        channel.rotateKey(newPublicKey());
        channels.saveAndFlush(channel);
        Site site = findSite(organizationId, channel.siteId());
        return views.channelView(channel, site.companyId(), channelTeams.teamIds(organizationId, id));
    }

    @Transactional
    public void deleteChannel(Actor actor, UUID id) {
        Permissions.requireManager(actor.role());
        channels.delete(findChannel(actor.organizationId(), id));
    }

    // Helpers

    /** Every area exists in the organization and belongs to the company (other companies' areas are refused). */
    private boolean teamsOfCompany(UUID organizationId, UUID companyId, List<UUID> teamIds) {
        return teamIds.stream()
                .allMatch(teamId -> teams.findByOrganizationIdAndId(organizationId, teamId)
                        .filter(team -> team.companyId().equals(companyId))
                        .isPresent());
    }

    private CompanyView companyView(UUID organizationId, Company company) {
        Map<UUID, ChannelSummary> summaries = channels.findByOrganizationId(organizationId).stream()
                .collect(Collectors.toMap(Channel::siteId, views::channelSummary));
        List<SiteView> siteViews = sites.findByOrganizationIdAndCompanyId(organizationId, company.id()).stream()
                .sorted(StructureViews.SITES)
                .map(site -> views.site(site, summaries.get(site.id())))
                .toList();
        List<TeamView> teamViews = teams.findByOrganizationIdAndCompanyId(organizationId, company.id()).stream()
                .sorted(StructureViews.TEAMS)
                .map(views::team)
                .toList();
        return views.company(company, siteViews, teamViews);
    }

    private @Nullable ChannelSummary channelSummary(UUID organizationId, UUID siteId) {
        return channels.findByOrganizationIdAndSiteId(organizationId, siteId)
                .map(views::channelSummary)
                .orElse(null);
    }

    private Company findCompany(UUID organizationId, UUID id) {
        return companies.findByOrganizationIdAndId(organizationId, id).orElseThrow(StructureNotFoundException::new);
    }

    private Site findSite(UUID organizationId, UUID id) {
        return sites.findByOrganizationIdAndId(organizationId, id).orElseThrow(StructureNotFoundException::new);
    }

    private Team findTeam(UUID organizationId, UUID id) {
        return teams.findByOrganizationIdAndId(organizationId, id).orElseThrow(StructureNotFoundException::new);
    }

    private Channel findChannel(UUID organizationId, UUID id) {
        return channels.findByOrganizationIdAndId(organizationId, id).orElseThrow(StructureNotFoundException::new);
    }

    /** The trimmed name, or the form error. */
    private static String validName(String name) {
        Fields fields = new Fields();
        String value = fields.name(name);
        fields.throwIfInvalid();
        return value;
    }

    /** The database has the last word on a name taken by a concurrent request. */
    private static <T> T saveUnique(Supplier<T> save, Supplier<StructureConflictException> conflict) {
        try {
            return save.get();
        } catch (DataIntegrityViolationException e) {
            if (e.getMostSpecificCause() instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
                throw conflict.get();
            }
            throw e;
        }
    }

    private static String newPublicKey() {
        return "pk_" + SecureTokens.newToken();
    }

    private static StructureConflictException companyNameTaken() {
        return new StructureConflictException("Nombre repetido", "Ya existe una empresa con ese nombre.");
    }

    private static StructureConflictException siteNameTaken() {
        return new StructureConflictException("Nombre repetido", "Ya existe un sitio con ese nombre en la empresa.");
    }

    private static StructureConflictException teamNameTaken() {
        return new StructureConflictException("Nombre repetido", "Ya existe un área con ese nombre en la empresa.");
    }

    private static StructureConflictException channelTaken() {
        return new StructureConflictException("Ya tiene canal", "Este sitio ya tiene un canal.");
    }
}
