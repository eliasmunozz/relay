package cl.relay.structure;

import java.util.List;

/** The structure as the caller may see it: companies by name, each with its sites and areas by name. */
public record StructureView(List<CompanyView> companies) {}
