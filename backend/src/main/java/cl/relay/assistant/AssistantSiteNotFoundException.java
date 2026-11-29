package cl.relay.assistant;

public class AssistantSiteNotFoundException extends RuntimeException {

    public AssistantSiteNotFoundException() {
        super("Site not found");
    }
}
