package cl.relay.panel.internal;

import cl.relay.members.Actor;
import cl.relay.members.Membership;
import cl.relay.structure.ChannelSettings;
import cl.relay.structure.ChannelView;
import cl.relay.structure.CompanyView;
import cl.relay.structure.FieldMode;
import cl.relay.structure.SiteView;
import cl.relay.structure.StructureAdministration;
import cl.relay.structure.StructureQueries;
import cl.relay.structure.StructureView;
import cl.relay.structure.TeamView;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Companies, sites, areas and web chat channels of the panel. The reads are open to every member (the agent's view is
 * filtered by the service); everything else is for owners and admins only, which the chain enforces. The rules are in
 * the structure module; this controller only maps them to HTTP. Form errors come from the service, field by field.
 */
@RestController
@RequestMapping("/api/panel")
class PanelStructureController {

    record NameRequest(@Nullable String name) {}

    record SiteRequest(@Nullable String name, @Nullable String url) {}

    record ChannelRequest(
            @Nullable String name,
            @Nullable String welcomeMessage,
            @Nullable FieldMode nameField,
            @Nullable FieldMode emailField,
            @Nullable FieldMode rutField,
            @Nullable List<String> allowedOrigins,
            @Nullable Boolean enabled,
            @Nullable List<UUID> teamIds) {}

    private final StructureQueries queries;
    private final StructureAdministration administration;

    PanelStructureController(StructureQueries queries, StructureAdministration administration) {
        this.queries = queries;
        this.administration = administration;
    }

    @GetMapping("/structure")
    StructureView structure(@CurrentMember Membership member) {
        return queries.structure(member);
    }

    @PostMapping("/companies")
    ResponseEntity<CompanyView> createCompany(@RequestBody NameRequest body, @CurrentMember Membership member) {
        CompanyView created = administration.createCompany(Actor.of(member), body.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/companies/{id}")
    CompanyView renameCompany(@PathVariable UUID id, @RequestBody NameRequest body, @CurrentMember Membership member) {
        return administration.renameCompany(Actor.of(member), id, body.name());
    }

    @DeleteMapping("/companies/{id}")
    ResponseEntity<Void> deleteCompany(@PathVariable UUID id, @CurrentMember Membership member) {
        administration.deleteCompany(Actor.of(member), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/companies/{companyId}/sites")
    ResponseEntity<SiteView> createSite(
            @PathVariable UUID companyId, @RequestBody SiteRequest body, @CurrentMember Membership member) {
        SiteView created = administration.createSite(Actor.of(member), companyId, body.name(), body.url());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/sites/{id}")
    SiteView updateSite(@PathVariable UUID id, @RequestBody SiteRequest body, @CurrentMember Membership member) {
        return administration.updateSite(Actor.of(member), id, body.name(), body.url());
    }

    @DeleteMapping("/sites/{id}")
    ResponseEntity<Void> deleteSite(@PathVariable UUID id, @CurrentMember Membership member) {
        administration.deleteSite(Actor.of(member), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/companies/{companyId}/teams")
    ResponseEntity<TeamView> createTeam(
            @PathVariable UUID companyId, @RequestBody NameRequest body, @CurrentMember Membership member) {
        TeamView created = administration.createTeam(Actor.of(member), companyId, body.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/teams/{id}")
    TeamView updateTeam(@PathVariable UUID id, @RequestBody NameRequest body, @CurrentMember Membership member) {
        return administration.updateTeam(Actor.of(member), id, body.name());
    }

    @DeleteMapping("/teams/{id}")
    ResponseEntity<Void> deleteTeam(@PathVariable UUID id, @CurrentMember Membership member) {
        administration.deleteTeam(Actor.of(member), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/sites/{siteId}/channel")
    ResponseEntity<ChannelView> createChannel(@PathVariable UUID siteId, @CurrentMember Membership member) {
        ChannelView created = administration.createChannel(Actor.of(member), siteId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/channels/{id}")
    ChannelView channel(@PathVariable UUID id, @CurrentMember Membership member) {
        return queries.channel(member, id);
    }

    @PutMapping("/channels/{id}")
    ChannelView updateChannel(
            @PathVariable UUID id, @RequestBody ChannelRequest body, @CurrentMember Membership member) {
        ChannelSettings settings = new ChannelSettings(
                body.name(),
                body.welcomeMessage(),
                body.nameField(),
                body.emailField(),
                body.rutField(),
                body.allowedOrigins(),
                body.enabled(),
                body.teamIds());
        return administration.updateChannel(Actor.of(member), id, settings);
    }

    @PostMapping("/channels/{id}/rotate-key")
    ChannelView rotateKey(@PathVariable UUID id, @CurrentMember Membership member) {
        return administration.rotateKey(Actor.of(member), id);
    }

    @DeleteMapping("/channels/{id}")
    ResponseEntity<Void> deleteChannel(@PathVariable UUID id, @CurrentMember Membership member) {
        administration.deleteChannel(Actor.of(member), id);
        return ResponseEntity.noContent().build();
    }
}
