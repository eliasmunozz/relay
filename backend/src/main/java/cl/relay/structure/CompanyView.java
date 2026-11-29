package cl.relay.structure;

import java.util.List;
import java.util.UUID;

public record CompanyView(UUID id, String name, List<SiteView> sites, List<TeamView> teams) {}
