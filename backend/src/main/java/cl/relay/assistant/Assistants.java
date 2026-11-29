package cl.relay.assistant;

import cl.relay.ai.AiPurpose;
import cl.relay.ai.AiResult;
import cl.relay.ai.AiService;
import cl.relay.conversations.AssistantConversations.Turn;
import cl.relay.conversations.SenderType;
import cl.relay.tenancy.TenantContext;
import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The AI assistant of each site, as the owner configures it, and the test the owner runs on the unsaved form. Every
 * method binds the organization itself; the saved settings are read in a transaction of their own.
 */
@Service
public class Assistants {

    public static final String DEFAULT_NAME = "relAI";
    public static final int DEFAULT_MAX_REPLIES = 8;

    static final int MAX_NAME_LENGTH = 40;
    static final int MAX_INSTRUCTIONS_LENGTH = 4000;
    static final int MAX_KNOWLEDGE_LENGTH = 20000;
    static final int MIN_MAX_REPLIES = 1;
    static final int MAX_MAX_REPLIES = 30;
    static final int MAX_TEST_MESSAGES = 20;
    static final int MAX_TEST_MESSAGE_LENGTH = 2000;

    /** Why the conversation goes to a person, for the members' system note. */
    public record Handoff(String reason, @Nullable String summary) {}

    /** What the test produced: the reply the visitor would read (if any) and the hand-off (if any). */
    public record TestReply(
            @Nullable String reply, @Nullable Handoff handoff) {}

    /** The site's name with its settings: the name goes into the prompt. */
    record Loaded(String siteName, AssistantSettings settings) {}

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final TransactionTemplate readOnlyTx;
    private final AiService ai;

    Assistants(JdbcClient jdbc, PlatformTransactionManager transactionManager, AiService ai) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setReadOnly(true);
        this.ai = ai;
    }

    /** The saved settings of a site; the defaults when it has none. @throws AssistantSiteNotFoundException */
    public AssistantSettings settings(UUID organizationId, UUID siteId) {
        return load(organizationId, siteId).settings();
    }

    /**
     * Saves the settings of a site after checking every field.
     *
     * @throws InvalidAssistantException with one message per field that is wrong
     * @throws AssistantSiteNotFoundException when the site is not in the organization
     */
    public AssistantSettings update(UUID organizationId, UUID siteId, AssistantUpdate input) {
        return TenantContext.callAs(
                organizationId,
                () -> tx.execute(status -> {
                    requireSite(organizationId, siteId);
                    Map<String, String> errors = new LinkedHashMap<>();
                    String name = checkName(input.name(), errors);
                    String instructions = strip(input.instructions());
                    if (instructions.length() > MAX_INSTRUCTIONS_LENGTH) {
                        errors.put("instructions", "Usa como máximo 4.000 caracteres.");
                    }
                    String knowledge = strip(input.knowledge());
                    if (knowledge.length() > MAX_KNOWLEDGE_LENGTH) {
                        errors.put("knowledge", "Usa como máximo 20.000 caracteres.");
                    }
                    Integer maxReplies = input.maxReplies();
                    if (maxReplies == null || maxReplies < MIN_MAX_REPLIES || maxReplies > MAX_MAX_REPLIES) {
                        errors.put("maxReplies", "Elige entre 1 y 30 respuestas.");
                    }
                    AssistantMode mode = parseMode(input.mode());
                    if (mode == null) {
                        errors.put("mode", "Elige cuándo atiende.");
                    }
                    List<UUID> teamIds = input.teamIds() == null
                            ? List.of()
                            : input.teamIds().stream().distinct().toList();
                    if (!teamIds.isEmpty()
                            && !offeredTeams(organizationId, siteId).containsAll(teamIds)) {
                        errors.put("teamIds", "Elige áreas de este sitio.");
                    }
                    boolean enabled = Boolean.TRUE.equals(input.enabled());
                    if (enabled && instructions.isEmpty()) {
                        errors.put("enabled", "Escribe las instrucciones antes de activarlo.");
                    }
                    if (!errors.isEmpty()) {
                        throw new InvalidAssistantException(errors);
                    }
                    jdbc.sql("""
                            INSERT INTO ai_assistant (organization_id, site_id, enabled, name, instructions, knowledge,
                                team_ids, mode, max_replies, updated_at)
                            VALUES (?, ?, ?, ?, ?, ?, CAST(? AS uuid[]), ?, ?, now())
                            ON CONFLICT (organization_id, site_id) DO UPDATE SET
                                enabled = EXCLUDED.enabled, name = EXCLUDED.name,
                                instructions = EXCLUDED.instructions, knowledge = EXCLUDED.knowledge,
                                team_ids = EXCLUDED.team_ids, mode = EXCLUDED.mode,
                                max_replies = EXCLUDED.max_replies, updated_at = now()
                            """)
                            .params(
                                    organizationId,
                                    siteId,
                                    enabled,
                                    name,
                                    instructions,
                                    knowledge,
                                    teamIds.stream().map(UUID::toString).toArray(String[]::new),
                                    mode.name(),
                                    maxReplies)
                            .update();
                    return read(organizationId, siteId).settings();
                }));
    }

    /**
     * Runs the unsaved form on a short conversation, with the model of the replies. The last message must be the
     * visitor's.
     *
     * @throws InvalidAssistantException for fields or messages that are not valid
     * @throws cl.relay.ai.AiUnavailableException when AI cannot be used for the organization now
     */
    public TestReply test(UUID organizationId, UUID siteId, AssistantTestRequest input) {
        String siteName =
                TenantContext.callAs(organizationId, () -> tx.execute(status -> requireSite(organizationId, siteId)));
        Map<String, String> errors = new LinkedHashMap<>();
        String name = checkName(input.name(), errors);
        String instructions = strip(input.instructions());
        if (instructions.length() > MAX_INSTRUCTIONS_LENGTH) {
            errors.put("instructions", "Usa como máximo 4.000 caracteres.");
        }
        String knowledge = strip(input.knowledge());
        if (knowledge.length() > MAX_KNOWLEDGE_LENGTH) {
            errors.put("knowledge", "Usa como máximo 20.000 caracteres.");
        }
        List<Turn> transcript = transcript(input.messages());
        if (transcript == null) {
            errors.put("messages", "Escribe un mensaje de prueba.");
        }
        if (!errors.isEmpty()) {
            throw new InvalidAssistantException(errors);
        }
        AiResult result = ai.complete(
                organizationId,
                AiPurpose.ASSISTANT_TEST,
                AssistantPrompt.request(name, siteName, instructions, knowledge, transcript));
        AssistantPrompt.Answer answer = AssistantPrompt.answer(result);
        Handoff handoff = answer.handOff() ? new Handoff(answer.reason(), answer.summary()) : null;
        return new TestReply(answer.text(), handoff);
    }

    /** The saved settings with the site's name, read in one transaction. */
    Loaded load(UUID organizationId, UUID siteId) {
        return TenantContext.callAs(organizationId, () -> readOnlyTx.execute(status -> read(organizationId, siteId)));
    }

    private Loaded read(UUID organizationId, UUID siteId) {
        String siteName = requireSite(organizationId, siteId);
        AssistantSettings settings = jdbc.sql("""
                        SELECT enabled, name, instructions, knowledge, team_ids, mode, max_replies
                        FROM ai_assistant WHERE organization_id = ? AND site_id = ?
                        """)
                .params(organizationId, siteId)
                .query((rs, row) -> new AssistantSettings(
                        siteId,
                        rs.getBoolean("enabled"),
                        rs.getString("name"),
                        rs.getString("instructions"),
                        rs.getString("knowledge"),
                        uuids(rs.getArray("team_ids")),
                        AssistantMode.valueOf(rs.getString("mode")),
                        rs.getInt("max_replies")))
                .optional()
                .orElseGet(() -> defaults(siteId));
        return new Loaded(siteName, settings);
    }

    static AssistantSettings defaults(UUID siteId) {
        return new AssistantSettings(
                siteId, false, DEFAULT_NAME, "", "", List.of(), AssistantMode.NO_AGENTS, DEFAULT_MAX_REPLIES);
    }

    /** The name of the site; @throws AssistantSiteNotFoundException when it is not in the organization. */
    private String requireSite(UUID organizationId, UUID siteId) {
        return jdbc.sql("SELECT name FROM site WHERE organization_id = ? AND id = ?")
                .params(organizationId, siteId)
                .query(String.class)
                .optional()
                .orElseThrow(AssistantSiteNotFoundException::new);
    }

    /** The areas that some channel of the site offers. */
    private Set<UUID> offeredTeams(UUID organizationId, UUID siteId) {
        return new HashSet<>(
                jdbc.sql("""
                        SELECT ct.team_id FROM channel_team ct
                        JOIN channel c ON c.organization_id = ct.organization_id AND c.id = ct.channel_id
                        WHERE c.organization_id = ? AND c.site_id = ?
                        """).params(organizationId, siteId).query(UUID.class).list());
    }

    private static String checkName(@Nullable String raw, Map<String, String> errors) {
        String name = strip(raw);
        if (name.isEmpty()) {
            errors.put("name", "Escribe el nombre.");
        } else if (name.length() > MAX_NAME_LENGTH) {
            errors.put("name", "Usa como máximo 40 caracteres.");
        }
        return name;
    }

    /** The visitor-side messages of the test, oldest first; null when they are not a valid conversation. */
    private static @Nullable List<Turn> transcript(@Nullable List<AssistantTestRequest.Message> messages) {
        if (messages == null || messages.isEmpty() || messages.size() > MAX_TEST_MESSAGES) {
            return null;
        }
        List<Turn> turns = new ArrayList<>();
        for (AssistantTestRequest.Message message : messages) {
            if (message == null || message.role() == null) {
                return null;
            }
            SenderType sender;
            try {
                sender = SenderType.valueOf(message.role());
            } catch (IllegalArgumentException e) {
                return null;
            }
            if (sender != SenderType.CONTACT && sender != SenderType.AI) {
                return null;
            }
            String text = strip(message.text());
            if (text.isEmpty() || text.length() > MAX_TEST_MESSAGE_LENGTH) {
                return null;
            }
            turns.add(new Turn(sender, text));
        }
        return turns.get(turns.size() - 1).senderType() == SenderType.CONTACT ? turns : null;
    }

    private static @Nullable AssistantMode parseMode(@Nullable String mode) {
        if (mode == null) {
            return null;
        }
        try {
            return AssistantMode.valueOf(mode.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static List<UUID> uuids(Array array) throws SQLException {
        return Arrays.stream((Object[]) array.getArray())
                .map(value -> UUID.fromString(value.toString()))
                .toList();
    }

    private static String strip(@Nullable String text) {
        return text == null ? "" : text.strip();
    }
}
