package com.project.lovesecret.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.auth.api.EmailRecipient;
import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** The contract of {@code auth.api.UserApi} that pairing and notification rely on (DATA-MODEL §3.1). */
@IntegrationTest
class UserApiTest {

    @Autowired
    UserApi users;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    /** A lock outside the caller's transaction would be released at once: refuse it loudly. */
    @Test
    void lockAndAssign_outsideATransaction_areRefused() {
        long a = TestPairing.insertUser(jdbc, "A", clock.instant());
        long b = TestPairing.insertUser(jdbc, "B", clock.instant());

        assertThatThrownBy(() -> users.lockForPairing(a, b)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> users.assignCouple(1, a, b)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void lockForPairing_insideATransaction_returnsBothInIdOrder() {
        long a = TestPairing.insertUser(jdbc, "A", clock.instant());
        long b = TestPairing.insertUser(jdbc, "B", clock.instant());

        var locked = transactions.execute(s -> users.lockForPairing(b, a));

        assertThat(locked).extracting(p -> p.id()).containsExactly(a, b);
        assertThat(locked).allSatisfy(p -> {
            assertThat(p.isPaired()).isFalse();
            assertThat(p.acceptsPairRequests()).isTrue();
        });
    }

    /** SPEC §7.4: the reminder e-mail goes to the stored address, greeting the current display name. */
    @Test
    void emailRecipient_returnsAddressAndName_emptyForUnknownUser() {
        long lan = TestPairing.insertUser(jdbc, "Lan", clock.instant());
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, lan);

        assertThat(users.emailRecipient(lan)).contains(new EmailRecipient(email, "Lan"));
        assertThat(users.emailRecipient(lan + 1000)).isEmpty();
    }
}
