package cl.relay.assistant;

import cl.relay.ai.AiPurpose;
import cl.relay.ai.AiRequest;
import cl.relay.ai.AiResult;
import cl.relay.ai.AiService;
import cl.relay.ai.AiUnavailableException;
import cl.relay.conversations.AssistantConversations;
import cl.relay.conversations.ConversationEvents.MessagePosted;
import cl.relay.conversations.ConversationStatus;
import cl.relay.conversations.SenderType;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Answers a visitor's message in a conversation that is in status AI, once the message has committed, on the
 * assistant's executor. The model's answer either becomes the reply or hands the conversation to people. Replies of one
 * conversation never overlap, so two messages sent at once are answered one after the other.
 */
@Component
class AssistantResponder {

    static final String FAREWELL =
            "Te paso con una persona del equipo para seguir ayudándote. Te responderán aquí mismo.";

    private static final Logger log = LoggerFactory.getLogger(AssistantResponder.class);
    private static final int STRIPES = 32;

    private final Assistants assistants;
    private final AssistantConversations conversations;
    private final AiService ai;
    private final Executor executor;
    private final Object[] locks = new Object[STRIPES];

    AssistantResponder(
            Assistants assistants,
            AssistantConversations conversations,
            AiService ai,
            @Qualifier("assistantExecutor") Executor executor) {
        this.assistants = assistants;
        this.conversations = conversations;
        this.ai = ai;
        this.executor = executor;
        for (int i = 0; i < STRIPES; i++) {
            locks[i] = new Object();
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(MessagePosted event) {
        if (event.message().senderType() != SenderType.CONTACT
                || event.conversation().status() != ConversationStatus.AI) {
            return;
        }
        UUID organizationId = event.organizationId();
        UUID conversationId = event.conversation().id();
        try {
            executor.execute(() -> respond(organizationId, conversationId));
        } catch (RejectedExecutionException e) {
            log.warn("Assistant reply for conversation {} was not scheduled", conversationId);
        }
    }

    /** Answers the newest visitor message of the conversation, if it still needs an answer. Never throws. */
    void respond(UUID organizationId, UUID conversationId) {
        synchronized (lockFor(conversationId)) {
            try {
                answer(organizationId, conversationId);
            } catch (RuntimeException e) {
                log.warn(
                        "Assistant failed on conversation {}: {}",
                        conversationId,
                        e.getClass().getSimpleName());
                handOffQuietly(organizationId, conversationId, "La IA no pudo responder.", null, null, null);
            }
        }
    }

    private void answer(UUID organizationId, UUID conversationId) {
        AssistantConversations.Pending pending = conversations.pending(organizationId, conversationId);
        if (pending == null) {
            return;
        }
        Assistants.Loaded loaded = assistants.load(organizationId, pending.siteId());
        AssistantSettings settings = loaded.settings();
        String name = settings.name();
        if (!settings.enabled()) {
            handOffQuietly(organizationId, conversationId, "El asistente está desactivado.", null, null, null);
            return;
        }
        if (pending.aiReplies() >= settings.maxReplies()) {
            handOffQuietly(
                    organizationId,
                    conversationId,
                    "Se alcanzó el máximo de respuestas de la IA.",
                    null,
                    FAREWELL,
                    name);
            return;
        }
        conversations.typing(organizationId, conversationId);
        AiResult result;
        try {
            AiRequest request = AssistantPrompt.request(
                    name, loaded.siteName(), settings.instructions(), settings.knowledge(), pending.transcript());
            result = ai.complete(organizationId, AiPurpose.ASSISTANT, request);
        } catch (AiUnavailableException e) {
            log.warn("Assistant unavailable for conversation {}: {}", conversationId, e.reason());
            String reason = e.reason() == AiUnavailableException.Reason.API_ERROR
                    ? "La IA no pudo responder."
                    : "La IA no está disponible para tu organización.";
            handOffQuietly(organizationId, conversationId, reason, null, FAREWELL, name);
            return;
        } catch (RuntimeException e) {
            log.warn(
                    "Assistant call failed for conversation {}: {}",
                    conversationId,
                    e.getClass().getSimpleName());
            handOffQuietly(organizationId, conversationId, "La IA no pudo responder.", null, FAREWELL, name);
            return;
        }
        AssistantPrompt.Answer answer = AssistantPrompt.answer(result);
        if (answer.handOff()) {
            String farewell = answer.text() != null ? answer.text() : FAREWELL;
            handOffQuietly(organizationId, conversationId, answer.reason(), answer.summary(), farewell, name);
            return;
        }
        conversations.reply(organizationId, conversationId, pending.lastContactMessageId(), name, answer.text());
    }

    /** A failed hand-off is logged and left alone: the conversation then stays as it is. */
    private void handOffQuietly(
            UUID organizationId,
            UUID conversationId,
            String reason,
            @Nullable String summary,
            @Nullable String farewell,
            @Nullable String name) {
        try {
            conversations.handOff(organizationId, conversationId, reason, summary, farewell, name);
        } catch (RuntimeException e) {
            log.warn(
                    "Hand-off of conversation {} failed: {}",
                    conversationId,
                    e.getClass().getSimpleName());
        }
    }

    private Object lockFor(UUID conversationId) {
        return locks[Math.floorMod(conversationId.hashCode(), STRIPES)];
    }
}
