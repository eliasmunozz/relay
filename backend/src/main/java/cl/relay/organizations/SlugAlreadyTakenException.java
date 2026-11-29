package cl.relay.organizations;

public class SlugAlreadyTakenException extends RuntimeException {

    public SlugAlreadyTakenException(String slug) {
        super("Slug already taken: " + slug);
    }
}
