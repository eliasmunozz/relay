/**
 * Structure of an organization: its companies, their sites (stores) and areas, and the web chat channel of each site.
 * Called with the organization bound ({@code TenantContext}), as the panel does; writes need an owner or an admin.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Structure")
package cl.relay.structure;
