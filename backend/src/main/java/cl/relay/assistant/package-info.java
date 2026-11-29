/**
 * The AI assistant of each site: its settings (name, instructions, knowledge, areas, when it attends and how many
 * replies it may give), the rule that says whether it takes a new conversation, and the replies it posts while a
 * conversation is in status AI. Called with the organization bound or with the organization passed in; it opens its
 * own transactions, never holds one while the model answers.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Assistant")
package cl.relay.assistant;
