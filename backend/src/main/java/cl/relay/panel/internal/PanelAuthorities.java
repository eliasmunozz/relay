package cl.relay.panel.internal;

/**
 * Authorities of a panel session. The session only stores the step reached at login; the member authorities are
 * added on each request from the membership read then ({@link PanelMembershipFilter}), never stored.
 */
final class PanelAuthorities {

    /** Logged in with a temporary password: may only change it (or log out). */
    static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";
    /** Logged in with their own password: may choose an organization. */
    static final String PANEL_USER = "PANEL_USER";
    /** Acting as an active member of an active organization. */
    static final String MEMBER = "MEMBER";

    /** Session attribute with the chosen organization id. */
    static final String ORGANIZATION_ATTRIBUTE = "relay.panel.organizationId";

    private PanelAuthorities() {}
}
