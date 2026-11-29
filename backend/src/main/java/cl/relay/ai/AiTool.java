package cl.relay.ai;

import java.util.Map;

/** A tool the model may call; {@code inputSchema} is the JSON schema of its input. */
public record AiTool(String name, String description, Map<String, Object> inputSchema) {}
