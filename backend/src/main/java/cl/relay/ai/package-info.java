/**
 * Calls to the Claude API on behalf of an organization: checks that the platform enabled AI for it and that it is
 * under its monthly token limit, and records what every call spent. Callers must not hold a transaction open while
 * they wait for an answer.
 */
@org.springframework.modulith.ApplicationModule(displayName = "AI")
package cl.relay.ai;
