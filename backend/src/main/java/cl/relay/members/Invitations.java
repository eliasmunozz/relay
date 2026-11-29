package cl.relay.members;

import cl.relay.mail.Mailer;
import cl.relay.members.internal.Invitation;
import cl.relay.members.internal.InvitationRepository;
import cl.relay.members.internal.Member;
import cl.relay.members.internal.MemberRepository;
import cl.relay.tenancy.TenantContext;
import cl.relay.users.InvalidFieldException;
import cl.relay.users.LinkExpiredException;
import cl.relay.users.SecureTokens;
import cl.relay.users.UserAccount;
import cl.relay.users.UserAccounts;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Invitations by link (sent by email and shown to whoever invites). The link carries a random token; only its hash is
 * stored. Opening and accepting a link happen before the organization is known: a database function finds it from
 * the token hash, and the rest runs with that organization bound.
 */
@Service
public class Invitations {

    public static final Duration VALIDITY = Duration.ofDays(7);

    private final InvitationRepository invitations;
    private final MemberRepository members;
    private final MemberAdministration administration;
    private final UserAccounts users;
    private final Mailer mailer;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String panelBaseUrl;

    Invitations(
            InvitationRepository invitations,
            MemberRepository members,
            MemberAdministration administration,
            UserAccounts users,
            Mailer mailer,
            JdbcClient jdbc,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${relay.panel.base-url}") String panelBaseUrl) {
        this.invitations = invitations;
        this.members = members;
        this.administration = administration;
        this.users = users;
        this.mailer = mailer;
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.panelBaseUrl = panelBaseUrl;
    }

    /** Pending (not accepted, not expired), newest first. */
    @Transactional(readOnly = true)
    public List<InvitationView> list(Actor actor) {
        return invitations
                .findByOrganizationIdAndAcceptedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                        actor.organizationId(), clock.instant())
                .stream()
                .map(Invitations::view)
                .toList();
    }

    /** A new invitation replaces a pending one to the same email. The link is emailed and returned. */
    @Transactional
    public InvitationCreated invite(Actor actor, String email, Role role) {
        administration.requireAssignable(actor, role);
        String normalized = UserAccounts.normalizeEmail(email);
        Optional<UserAccount> user = users.findByEmail(normalized);
        if (user.isPresent()
                && members.findByOrganizationIdAndUserId(
                                actor.organizationId(), user.get().id())
                        .isPresent()) {
            throw new AlreadyMemberException();
        }
        invitations.deletePending(actor.organizationId(), normalized);
        String token = SecureTokens.newToken();
        Instant now = clock.instant();
        Invitation invitation = invitations.saveAndFlush(new Invitation(
                actor.organizationId(),
                normalized,
                role,
                SecureTokens.hash(token),
                actor.memberId(),
                now,
                now.plus(VALIDITY)));
        String link = panelBaseUrl + "/invitacion#t=" + token;
        String organizationName = organizationName(actor.organizationId());
        mailer.send(
                normalized, "Te invitaron a " + organizationName + " en Relay", """
                Hola:

                Te invitaron a unirte a %s en Relay. Para aceptar, abre este enlace (vence en 7 días):

                %s

                Si no esperabas esta invitación, puedes ignorar este correo.
                """.formatted(organizationName, link));
        return new InvitationCreated(view(invitation), link);
    }

    /** Whoever could have sent it may revoke it. */
    @Transactional
    public void revoke(Actor actor, UUID invitationId) {
        Invitation invitation = invitations
                .findByOrganizationIdAndId(actor.organizationId(), invitationId)
                .orElseThrow(MemberNotFoundException::new);
        administration.requireAssignable(actor, invitation.role());
        invitations.delete(invitation);
    }

    /** What the invitation page shows. Throws {@link LinkExpiredException} for an unknown, used or expired link. */
    public InvitationPreview lookup(String token) {
        UUID organizationId = organizationOf(token);
        return TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    Invitation invitation = pending(invitations.findByTokenHash(SecureTokens.hash(token)));
                    boolean existingUser = users.findByEmail(invitation.email()).isPresent();
                    return new InvitationPreview(
                            organizationName(organizationId), invitation.email(), invitation.role(), existingUser);
                }));
    }

    /**
     * Accepts the invitation. A new person creates their account with {@code name} and {@code password}; someone who
     * already has an account confirms it with their password (a failed attempt counts towards their lockout).
     */
    public void accept(String token, @Nullable String name, String password) {
        UUID organizationId = organizationOf(token);
        InvitationPreview preview = lookup(token);
        if (preview.existingUser()
                && users.authenticate(preview.email(), password).isEmpty()) {
            throw new InvitationCredentialsException();
        }
        TenantContext.callAs(
                organizationId,
                () -> transactions.execute(status -> {
                    Invitation invitation = pending(invitations.lockByTokenHash(SecureTokens.hash(token)));
                    UserAccount user = users.findByEmail(invitation.email())
                            .orElseGet(() -> users.create(requireName(name), invitation.email(), password, false));
                    if (members.findByOrganizationIdAndUserId(organizationId, user.id())
                            .isEmpty()) {
                        if (invitation.role() == Role.OWNER && administration.ownerExists(organizationId)) {
                            throw new LinkExpiredException();
                        }
                        members.save(new Member(organizationId, user.id(), invitation.role()));
                    }
                    invitation.markAccepted(clock.instant());
                    return null;
                }));
    }

    private UUID organizationOf(String token) {
        if (token == null || token.isBlank()) {
            throw new LinkExpiredException();
        }
        UUID organizationId = jdbc.sql("SELECT invitation_organization(?)")
                .param(SecureTokens.hash(token))
                .query(UUID.class)
                .optional()
                .orElse(null);
        if (organizationId == null || organizationName(organizationId) == null) {
            throw new LinkExpiredException();
        }
        return organizationId;
    }

    private Invitation pending(Optional<Invitation> found) {
        return found.filter(invitation -> invitation.isPending(clock.instant())).orElseThrow(LinkExpiredException::new);
    }

    /** Name of an active organization, or null: links of a suspended organization do not work. */
    private @Nullable String organizationName(UUID organizationId) {
        return jdbc.sql("SELECT name FROM organization WHERE id = ? AND status = 'ACTIVE'")
                .param(organizationId)
                .query(String.class)
                .optional()
                .orElse(null);
    }

    private static String requireName(@Nullable String name) {
        if (name == null || name.isBlank()) {
            throw new InvalidFieldException("name", "Escribe tu nombre.");
        }
        if (name.strip().length() > 120) {
            throw new InvalidFieldException("name", "Usa como máximo 120 caracteres.");
        }
        return name;
    }

    private static InvitationView view(Invitation invitation) {
        return new InvitationView(
                invitation.id(), invitation.email(), invitation.role(), invitation.expiresAt(), invitation.createdAt());
    }
}
