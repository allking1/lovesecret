package com.project.lovesecret;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.support.IntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** The app starts on a real MySQL 8.4, Flyway runs, and the database stores full Unicode. */
@IntegrationTest
class LovesecretApplicationTests {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Flyway flyway;

    @Test
    void contextLoadsOnMySql() {
        String version = jdbc.queryForObject("SELECT VERSION()", String.class);
        assertThat(version).startsWith("8.4");
    }

    @Test
    void flywayHasNoPendingMigrations() {
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void databaseUsesUtf8mb4() {
        String charset = jdbc.queryForObject("SELECT @@character_set_database", String.class);
        assertThat(charset).isEqualTo("utf8mb4");
    }

    /** 4-byte characters (emoji) survive a write/read round trip through JDBC. */
    @Test
    void emojiAndVietnameseRoundTrip() {
        String text = "Yêu 😀 nhiều ❤️";
        String stored = jdbc.execute((java.sql.Connection connection) -> {
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE TEMPORARY TABLE charset_probe (txt VARCHAR(50)) DEFAULT CHARSET=utf8mb4");
            }
            try (var insert = connection.prepareStatement("INSERT INTO charset_probe VALUES (?)")) {
                insert.setString(1, text);
                insert.executeUpdate();
            }
            try (var select = connection.createStatement();
                    var rows = select.executeQuery("SELECT txt FROM charset_probe")) {
                rows.next();
                String value = rows.getString(1);
                select.execute("DROP TEMPORARY TABLE charset_probe");
                return value;
            }
        });
        assertThat(stored).isEqualTo(text);
    }
}
