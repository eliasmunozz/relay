package cl.relay.mail.internal;

import cl.relay.mail.Mailer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * SMTP when {@code spring.mail.host} is set (Mailpit in development); otherwise emails are only logged, without their
 * body unless {@code relay.mail.log-body} is on, since bodies carry single-use links.
 */
@Configuration(proxyBeanMethods = false)
class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    Mailer mailer(
            ObjectProvider<JavaMailSender> sender,
            @Value("${relay.mail.from}") String from,
            @Value("${relay.mail.log-body:false}") boolean logBody) {
        JavaMailSender smtp = sender.getIfAvailable();
        if (smtp == null) {
            return (to, subject, text) -> {
                if (logBody) {
                    log.info("Email not sent (no SMTP configured) to {}: {}\n{}", to, subject, text);
                } else {
                    log.warn("Email not sent (no SMTP configured): {}", subject);
                }
            };
        }
        return (to, subject, text) -> {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(text);
            try {
                smtp.send(message);
            } catch (MailException e) {
                log.error("Could not send email \"{}\"", subject, e);
            }
        };
    }
}
