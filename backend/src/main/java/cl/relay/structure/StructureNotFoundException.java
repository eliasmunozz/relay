package cl.relay.structure;

/** The id does not exist in the organization (another organization's ids look the same: RLS hides them). */
public class StructureNotFoundException extends RuntimeException {

    public StructureNotFoundException() {
        super("Structure item not found");
    }
}
