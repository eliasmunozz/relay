package cl.relay.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.relay.support.TestTeams;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
class UserAccountsTest {

    private static final String PASSWORD = "contraseña-correcta";

    @Autowired
    UserAccounts users;

    @Autowired
    JdbcClient jdbc;

    @Test
    void emailIsNormalizedAndLoginIgnoresItsCase() {
        String email = TestTeams.uniqueEmail("caso");
        users.create("Ana", "  " + email.toUpperCase() + " ", PASSWORD, false);

        assertThat(users.authenticate(email.toUpperCase(), PASSWORD))
                .get()
                .extracting(UserAccount::email)
                .isEqualTo(email);
    }

    @Test
    void fiveFailuresLockTheAccountEvenForTheRightPassword() {
        String email = newUser();
        for (int i = 0; i < LoginLockout.MAX_FAILED_LOGINS; i++) {
            assertThat(users.authenticate(email, "incorrecta-" + i)).isEmpty();
        }

        assertThat(users.authenticate(email, PASSWORD)).as("locked").isEmpty();

        jdbc.sql("UPDATE app_user SET locked_until = now() - interval '1 second' WHERE email = ?")
                .param(email)
                .update();
        assertThat(users.authenticate(email, PASSWORD)).as("lock expired").isPresent();
    }

    @Test
    void aSuccessfulLoginResetsTheFailureCount() {
        String email = newUser();
        for (int i = 0; i < LoginLockout.MAX_FAILED_LOGINS - 1; i++) {
            users.authenticate(email, "incorrecta");
        }
        assertThat(users.authenticate(email, PASSWORD)).isPresent();
        users.authenticate(email, "incorrecta");

        assertThat(users.authenticate(email, PASSWORD)).isPresent();
    }

    @Test
    void unknownEmailAndOverlongPasswordJustFail() {
        assertThat(users.authenticate(TestTeams.uniqueEmail("nadie"), PASSWORD)).isEmpty();
        assertThat(users.authenticate(newUser(), "ñ".repeat(100))).isEmpty();
    }

    @Test
    void temporaryPasswordMustBeChangedWithoutRetypingIt() {
        UserAccount user = users.create("Temporal", TestTeams.uniqueEmail("temporal"), PASSWORD, true);
        assertThat(user.mustChangePassword()).isTrue();

        UserAccount changed = users.changePassword(user.id(), null, "elegida-por-mi", null);

        assertThat(changed.mustChangePassword()).isFalse();
        assertThat(users.authenticate(user.email(), "elegida-por-mi")).isPresent();
    }

    @Test
    void ownPasswordChangeNeedsTheCurrentOneAndANewValidOne() {
        UUID id = users.findByEmail(newUser()).orElseThrow().id();

        assertField(() -> users.changePassword(id, null, "nueva-contraseña", null), "currentPassword");
        assertField(() -> users.changePassword(id, "incorrecta", "nueva-contraseña", null), "currentPassword");
        assertField(() -> users.changePassword(id, PASSWORD, "corta", null), "newPassword");
        assertField(() -> users.changePassword(id, PASSWORD, PASSWORD, null), "newPassword");

        users.changePassword(id, PASSWORD, "nueva-contraseña", null);
    }

    @Test
    void temporaryPasswordSetBySomeoneElseForcesAChange() {
        String email = newUser();
        UUID id = users.findByEmail(email).orElseThrow().id();

        users.setTemporaryPassword(id, "asignada-por-admin");

        assertThat(users.authenticate(email, PASSWORD)).isEmpty();
        assertThat(users.authenticate(email, "asignada-por-admin"))
                .get()
                .extracting(UserAccount::mustChangePassword)
                .isEqualTo(true);
    }

    @Test
    void recoveryLinkWorksOnceAndOnlyTheLatestOne() {
        String email = newUser();
        String first = users.startPasswordReset(email).orElseThrow().token();
        String latest = users.startPasswordReset(email).orElseThrow().token();

        assertThatThrownBy(() -> users.completePasswordReset(first, "recuperada-1234"))
                .isInstanceOf(LinkExpiredException.class);
        assertField(() -> users.completePasswordReset(latest, "corta"), "newPassword");

        users.completePasswordReset(latest, "recuperada-1234");

        assertThat(users.authenticate(email, "recuperada-1234")).isPresent();
        assertThatThrownBy(() -> users.completePasswordReset(latest, "otra-vez-1234"))
                .isInstanceOf(LinkExpiredException.class);
    }

    @Test
    void expiredRecoveryLinkIsRejectedAndUnknownEmailGetsNoLink() {
        String email = newUser();
        String token = users.startPasswordReset(email).orElseThrow().token();
        jdbc.sql("UPDATE password_reset_token SET expires_at = now() - interval '1 second' WHERE token_hash = ?")
                .param(SecureTokens.hash(token))
                .update();

        assertThatThrownBy(() -> users.completePasswordReset(token, "recuperada-1234"))
                .isInstanceOf(LinkExpiredException.class);
        assertThat(users.startPasswordReset(TestTeams.uniqueEmail("nadie"))).isEmpty();
    }

    @Test
    void recoveryUnlocksTheAccount() {
        String email = newUser();
        for (int i = 0; i < LoginLockout.MAX_FAILED_LOGINS; i++) {
            users.authenticate(email, "incorrecta");
        }

        users.completePasswordReset(
                users.startPasswordReset(email).orElseThrow().token(), "recuperada-1234");

        assertThat(users.authenticate(email, "recuperada-1234")).isPresent();
    }

    private String newUser() {
        String email = TestTeams.uniqueEmail("usuario");
        users.create("Usuario", email, PASSWORD, false);
        return email;
    }

    private static void assertField(Runnable action, String field) {
        assertThatThrownBy(action::run)
                .isInstanceOf(InvalidFieldException.class)
                .extracting(e -> ((InvalidFieldException) e).field())
                .isEqualTo(field);
    }
}
