package cl.relay.structure;

/** The change clashes with what exists: a name already taken, a second channel on a site, a company still in use. */
public class StructureConflictException extends RuntimeException {

    private final String title;

    public StructureConflictException(String title, String detail) {
        super(detail);
        this.title = title;
    }

    public String title() {
        return title;
    }
}
