package cl.relay.mail;

/**
 * Sends plain text emails. Sending never fails the caller: the flows that send links also show them (invitations) or
 * can be retried (recovery), so a failure is only logged.
 */
public interface Mailer {

    void send(String to, String subject, String text);
}
