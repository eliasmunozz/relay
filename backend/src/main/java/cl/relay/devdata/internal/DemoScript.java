package cl.relay.devdata.internal;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One conversation of the example data, as the visitor, the assistant and the member wrote it. The seeder adds the
 * system notes (who took it, who closed it, the assistant's hand-off) and turns the minutes into timestamps before now.
 *
 * @param rutNumber the RUT without its check digit (the seeder computes it), or null when the visitor gave none
 * @param agent full name of the member who took it; null while it waits in the queue or the assistant attends it
 * @param unread for an assigned conversation: the visitor's messages after the member's last reply are unread
 * @param startedMinutesAgo when the visitor wrote the first message
 * @param lines what each one wrote, in order; the assistant's lines are written under its name
 * @param handoff when the assistant handed it to the team: the reason and a summary (the seeder writes the hand-off
 *     after the assistant's last line before the first member line, or after the last line when no member wrote)
 * @param insight how the assistant classified it, for a closed conversation; null when nothing analyzes it
 */
record DemoScript(
        String contactName,
        @Nullable String email,
        @Nullable Integer rutNumber,
        String site,
        String team,
        Outcome outcome,
        @Nullable String agent,
        boolean unread,
        int startedMinutesAgo,
        List<Line> lines,
        @Nullable Handoff handoff,
        @Nullable Insight insight) {

    /** A conversation without assistant, hand-off or analysis: the form the scripts were written in. */
    DemoScript(
            String contactName,
            @Nullable String email,
            @Nullable Integer rutNumber,
            String site,
            String team,
            Outcome outcome,
            @Nullable String agent,
            boolean unread,
            int startedMinutesAgo,
            List<Line> lines) {
        this(contactName, email, rutNumber, site, team, outcome, agent, unread, startedMinutesAgo, lines, null, null);
    }

    /** WAITING: in the queue; AI: the assistant attends it; ASSIGNED: a member has it; CLOSED: finished. */
    enum Outcome {
        WAITING,
        AI,
        ASSIGNED,
        CLOSED
    }

    enum Speaker {
        CONTACT,
        MEMBER,
        AI
    }

    /** @param minute minutes after the conversation started */
    record Line(Speaker speaker, int minute, String body) {}

    /**
     * The assistant handed the conversation to the team.
     *
     * @param reason why, as the note reads it; it ends with a period
     * @param summary a short recap for the member, or null when there is none
     */
    record Handoff(String reason, @Nullable String summary) {}

    /**
     * How the assistant classified a closed conversation.
     *
     * @param category the name of one of the organization's categories
     * @param kind QUESTION, COMPLAINT, PURCHASE or OTHER
     * @param sentiment POSITIVE, NEUTRAL or NEGATIVE
     * @param products the products mentioned, by the name the catalog uses
     */
    record Insight(
            String category,
            String topic,
            String kind,
            String sentiment,
            boolean resolved,
            List<String> products,
            String summary) {}

    static Line visitor(int minute, String body) {
        return new Line(Speaker.CONTACT, minute, body);
    }

    static Line member(int minute, String body) {
        return new Line(Speaker.MEMBER, minute, body);
    }

    static Line assistant(int minute, String body) {
        return new Line(Speaker.AI, minute, body);
    }

    /** The same conversation, handed over by the assistant with this reason and summary. */
    DemoScript withHandoff(String reason, @Nullable String summary) {
        return new DemoScript(
                contactName,
                email,
                rutNumber,
                site,
                team,
                outcome,
                agent,
                unread,
                startedMinutesAgo,
                lines,
                new Handoff(reason, summary),
                insight);
    }

    /** The same conversation, classified this way once it is closed. */
    DemoScript withInsight(
            String category,
            String topic,
            String kind,
            String sentiment,
            boolean resolved,
            List<String> products,
            String summary) {
        return new DemoScript(
                contactName,
                email,
                rutNumber,
                site,
                team,
                outcome,
                agent,
                unread,
                startedMinutesAgo,
                lines,
                handoff,
                new Insight(category, topic, kind, sentiment, resolved, products, summary));
    }
}
