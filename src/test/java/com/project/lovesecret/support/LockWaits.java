package com.project.lovesecret.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Lets a test force one exact interleaving of two transactions: "hold a row lock, wait until the other
 * transaction is blocked on it, then commit". The wait reads {@code performance_schema.data_lock_waits},
 * which needs a privileged account, so it connects as the container's root user (same password).
 *
 * <p>Polling a condition with a short pause is fine here: it waits for the database state, not for a
 * business deadline (those use {@link MutableClock}).
 */
public final class LockWaits {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final long POLL_MILLIS = 5;

    private LockWaits() {}

    /** Blocks until at least {@code count} transactions are waiting for a row lock. */
    public static void awaitWaiting(MySQLContainer mysql, int count) throws Exception {
        Instant giveUp = Instant.now().plus(TIMEOUT);
        try (Connection root = DriverManager.getConnection(mysql.getJdbcUrl(), "root", mysql.getPassword());
                Statement statement = root.createStatement()) {
            while (waiting(statement) < count) {
                if (Instant.now().isAfter(giveUp)) {
                    throw new IllegalStateException("No transaction started waiting for a lock within " + TIMEOUT);
                }
                Thread.sleep(POLL_MILLIS);
            }
        }
    }

    private static int waiting(Statement statement) throws Exception {
        try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM performance_schema.data_lock_waits")) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
