package cl.relay.ai;

/**
 * AI for one organization this month.
 *
 * @param configured whether the server has an API key
 * @param usedThisMonth input plus output tokens since the start of the month (UTC)
 */
public record AiStatus(boolean configured, boolean enabled, int monthlyTokenLimit, long usedThisMonth) {

    /** Whether a call would be allowed now. */
    public boolean available() {
        return configured && enabled && usedThisMonth < monthlyTokenLimit;
    }
}
