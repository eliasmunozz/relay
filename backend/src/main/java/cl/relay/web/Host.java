package cl.relay.web;

/** The hosts one Relay jar answers to. Each has its own security chain, CSP and Angular app. */
public enum Host {
    /** Panel for agents and admins of an organization ({@code app.}). */
    PANEL("panel"),
    /** Widget embedded in the stores ({@code widget.}). */
    WIDGET("widget"),
    /** Relay super admin ({@code plataforma.}). */
    PLATFORM("platform");

    private final String staticDir;

    Host(String staticDir) {
        this.staticDir = staticDir;
    }

    /** Folder under {@code classpath:static/} with this host's compiled Angular app. */
    public String staticDir() {
        return staticDir;
    }
}
