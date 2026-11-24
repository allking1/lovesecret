package com.project.lovesecret.common.quota;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Per-day counters shared by every daily limit (DATA-MODEL §3.10). Holds only the mechanism; the
 * limit comes from the caller's configuration.
 *
 * <p>Deliberately <b>not</b> {@code @Transactional}: the statements join the caller's transaction.
 * The caller decides whether the count rolls back with the operation (code change, star gift: only
 * successes count) or must survive its failure (pair request, BR-PR-6: run it in its own transaction
 * first).
 *
 * <p>Concurrency: the {@code UPDATE … WHERE used + :n <= :limit} always reads the latest committed
 * row and locks it, so two requests cannot both slip under the limit. The row is created with
 * {@code INSERT … ON DUPLICATE KEY UPDATE}, which takes an exclusive lock at once; {@code INSERT
 * IGNORE} would take a shared lock, and two requests upgrading it at the same time deadlock.
 */
@Component
public class DailyQuota {

    private final JdbcClient jdbc;

    public DailyQuota(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Counts {@code amount} more if that stays within {@code limit}.
     *
     * @return {@code false} when the limit would be exceeded; nothing is counted then
     */
    public boolean tryConsume(QuotaKey key, int amount, int limit) {
        if (amount <= 0 || limit < 0) {
            throw new IllegalArgumentException("amount must be positive and limit not negative");
        }
        jdbc.sql("""
                        INSERT INTO daily_quota (user_id, quota_type, quota_date, used)
                        VALUES (:userId, :type, :date, 0)
                        ON DUPLICATE KEY UPDATE used = used
                        """)
                .param("userId", key.userId())
                .param("type", key.type().name())
                .param("date", key.date())
                .update();
        int updated = jdbc.sql("""
                        UPDATE daily_quota SET used = used + :amount
                        WHERE user_id = :userId AND quota_type = :type AND quota_date = :date
                          AND used + :amount <= :limit
                        """)
                .param("amount", amount)
                .param("limit", limit)
                .param("userId", key.userId())
                .param("type", key.type().name())
                .param("date", key.date())
                .update();
        return updated == 1;
    }

    /** How much is used; 0 when nothing was counted that day. */
    public int used(QuotaKey key) {
        return jdbc.sql("""
                        SELECT used FROM daily_quota
                        WHERE user_id = :userId AND quota_type = :type AND quota_date = :date
                        """)
                .param("userId", key.userId())
                .param("type", key.type().name())
                .param("date", key.date())
                .query(Integer.class)
                .optional()
                .orElse(0);
    }

    /** {@code limit - used}, never negative (e.g. after the limit was lowered in configuration). */
    public int remaining(QuotaKey key, int limit) {
        return Math.max(0, limit - used(key));
    }
}
