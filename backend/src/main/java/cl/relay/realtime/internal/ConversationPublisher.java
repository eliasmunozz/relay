package cl.relay.realtime.internal;

import cl.relay.conversations.ConversationEvents.AssistantTyping;
import cl.relay.conversations.ConversationEvents.ConversationChanged;
import cl.relay.conversations.ConversationEvents.MessagePosted;
import cl.relay.conversations.ConversationStatus;
import cl.relay.conversations.ConversationView;
import cl.relay.conversations.Inbox;
import cl.relay.conversations.Inbox.Recipient;
import cl.relay.conversations.MessageView;
import cl.relay.conversations.SenderType;
import cl.relay.conversations.VisitorMessageView;
import cl.relay.realtime.Destinations;
import cl.relay.tenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Pushes conversation changes once their transaction committed. Each member gets them in their own queue, decided
 * here from the database at send time: full data only for those who may see the conversation now, a bare "gone" for
 * those whose list must drop it. The visitor gets what concerns them, without internal data or system notes.
 */
@Component
class ConversationPublisher {

    /** {@code type}: "message" (with message), "conversation" (state only) or "gone" (only the id). */
    record MemberEvent(
            String type,
            UUID conversationId,
            @Nullable MessageView message,
            @Nullable ConversationView conversation) {}

    record VisitorEvent(String type, @Nullable VisitorMessageView message, ConversationStatus status) {}

    private final SimpMessagingTemplate messaging;
    private final Inbox inbox;

    ConversationPublisher(SimpMessagingTemplate messaging, Inbox inbox) {
        this.messaging = messaging;
        this.inbox = inbox;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MessagePosted event) {
        ConversationView conversation = event.conversation();
        toMembers(event.organizationId(), conversation, event.message());
        boolean visible = event.message().senderType() != SenderType.SYSTEM;
        messaging.convertAndSend(
                Destinations.visitorConversation(conversation.id()),
                visible
                        ? new VisitorEvent("message", event.message().forVisitor(), conversation.status())
                        : new VisitorEvent("conversation", null, conversation.status()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ConversationChanged event) {
        ConversationView conversation = event.conversation();
        toMembers(event.organizationId(), conversation, null);
        messaging.convertAndSend(
                Destinations.visitorConversation(conversation.id()),
                new VisitorEvent("conversation", null, conversation.status()));
    }

    /** The assistant is writing: only the visitor sees it, and nothing is stored. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(AssistantTyping event) {
        messaging.convertAndSend(
                Destinations.visitorConversation(event.conversationId()),
                new VisitorEvent("typing", null, ConversationStatus.AI));
    }

    private void toMembers(UUID organizationId, ConversationView conversation, @Nullable MessageView message) {
        List<Recipient> recipients =
                TenantContext.callAs(organizationId, () -> inbox.recipients(organizationId, conversation));
        MemberEvent full =
                new MemberEvent(message != null ? "message" : "conversation", conversation.id(), message, conversation);
        MemberEvent gone = new MemberEvent("gone", conversation.id(), null, null);
        for (Recipient recipient : recipients) {
            messaging.convertAndSendToUser(
                    Destinations.memberUser(recipient.memberId()),
                    Destinations.MEMBER_QUEUE,
                    recipient.canView() ? full : gone);
        }
    }
}
