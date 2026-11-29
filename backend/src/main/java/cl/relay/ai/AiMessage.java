package cl.relay.ai;

/** One turn of the conversation sent to the model. */
public record AiMessage(Role role, String text) {

    public enum Role {
        USER,
        ASSISTANT
    }

    public static AiMessage user(String text) {
        return new AiMessage(Role.USER, text);
    }

    public static AiMessage assistant(String text) {
        return new AiMessage(Role.ASSISTANT, text);
    }
}
