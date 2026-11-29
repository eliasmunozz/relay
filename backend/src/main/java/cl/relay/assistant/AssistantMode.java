package cl.relay.assistant;

/** When the assistant attends a new conversation of an area of its site. */
public enum AssistantMode {
    /** Every conversation of the area. */
    ALWAYS,
    /** Only while the area is out of hours (or a holiday). */
    OUTSIDE_HOURS,
    /** While the area is out of hours, or nobody connected may take its conversations. */
    NO_AGENTS
}
