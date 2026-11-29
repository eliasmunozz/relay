/**
 * Conversations between contacts (visitors) and members: contacts, visitor tokens, conversations and messages, and
 * who may see each conversation. Publishes events after each change; the realtime module pushes them over STOMP.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Conversations")
package cl.relay.conversations;
