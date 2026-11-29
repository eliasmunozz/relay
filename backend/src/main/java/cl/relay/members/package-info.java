/**
 * Members of an organization: role (owner, admin, agent), status, access by area, invitations, and who may manage
 * whom. Called with the organization bound ({@code TenantContext}), except the login and invitation link lookups.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Members")
package cl.relay.members;
