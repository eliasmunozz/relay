package cl.relay.ai;

/**
 * Sends one request to the model. The app uses the Claude API; tests replace it with a fake, so no test calls the real
 * API. Only {@link AiService} calls it: it checks the organization's settings and records the usage.
 */
public interface AiClient {

    /** Whether an API key is set; without one AI stays off everywhere. */
    boolean configured();

    /** @throws AiUnavailableException when the API fails, times out or answers something unusable */
    AiResult send(String model, AiRequest request);
}
