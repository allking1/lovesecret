package com.project.lovesecret.common.quota;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** The shared per-day counter (DATA-MODEL §3.10) on real MySQL. */
@IntegrationTest
class DailyQuotaTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 17);

    @Autowired
    DailyQuota quota;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    private QuotaKey key;

    @BeforeEach
    void user() {
        long userId = TestPairing.insertUser(jdbc, "An", clock.instant());
        key = new QuotaKey(userId, QuotaType.STAR_GIFT, TODAY);
    }

    @Test
    void countsUpToTheLimitAndNoFurther() {
        assertThat(consume(4, 10)).isTrue();
        assertThat(consume(6, 10)).isTrue();
        assertThat(consume(1, 10)).isFalse();

        assertThat(quota.used(key)).isEqualTo(10);
        assertThat(quota.remaining(key, 10)).isZero();
    }

    @Test
    void aRefusedAmountCountsNothing() {
        consume(7, 10);

        assertThat(consume(4, 10)).isFalse();
        assertThat(quota.used(key)).isEqualTo(7);
    }

    @Test
    void nothingCounted_isZero() {
        assertThat(quota.used(key)).isZero();
        assertThat(quota.remaining(key, 10)).isEqualTo(10);
    }

    @Test
    void eachDayAndTypeHasItsOwnCounter() {
        consume(10, 10);
        QuotaKey tomorrow = new QuotaKey(key.userId(), key.type(), TODAY.plusDays(1));
        QuotaKey otherType = new QuotaKey(key.userId(), QuotaType.PAIR_REQUEST, TODAY);

        Boolean tomorrowCounted = transactions.execute(s -> quota.tryConsume(tomorrow, 1, 10));
        Boolean otherTypeCounted = transactions.execute(s -> quota.tryConsume(otherType, 1, 10));

        assertThat(tomorrowCounted).isTrue();
        assertThat(otherTypeCounted).isTrue();
    }

    @Test
    void rollingBackTheCallersTransaction_undoesTheCount() {
        transactions.executeWithoutResult(status -> {
            quota.tryConsume(key, 3, 10);
            status.setRollbackOnly();
        });

        assertThat(quota.used(key)).isZero();
    }

    /** 15 parallel attempts on a fresh day (no row yet): exactly 10 counted, no deadlock. */
    @Test
    void parallelConsumers_neverExceedTheLimit() throws Exception {
        List<Boolean> results = Concurrently.repeat(15, () -> consume(1, 10));

        assertThat(results.stream().filter(ok -> ok).count()).isEqualTo(10);
        assertThat(quota.used(key)).isEqualTo(10);
    }

    private boolean consume(int amount, int limit) {
        return Boolean.TRUE.equals(transactions.execute(s -> quota.tryConsume(key, amount, limit)));
    }
}
