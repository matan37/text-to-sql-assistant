package com.text2sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import com.text2sql.sql.QueryExecutionException;
import com.text2sql.sql.QueryExecutor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/** Bypasses the SQL validator on purpose: the database must be safe on its own. */
class DatabaseSecurityTest extends IntegrationTest {

    @Autowired QueryExecutor executor;

    /** Even after switching the session to read-write, the role has no write privileges. */
    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO categories (name) VALUES ('x')",
            "UPDATE products SET price = 0",
            "DELETE FROM order_items",
            "TRUNCATE order_items",
            "DROP TABLE order_items",
            "CREATE TABLE evil (id INT)",
            "SELECT * FROM flyway_schema_history"})
    void readOnlyRoleLacksPrivileges(String sql) throws SQLException {
        try (Connection connection = connectAsReadOnlyUser(); Statement statement = connection.createStatement()) {
            statement.execute("SET default_transaction_read_only = off");
            assertThatThrownBy(() -> statement.execute(sql))
                    .isInstanceOf(SQLException.class)
                    .extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
        }
    }

    @Test
    void roleDefaultsAreReadOnlyWithATimeout() throws SQLException {
        try (Connection connection = connectAsReadOnlyUser(); Statement statement = connection.createStatement()) {
            assertThat(show(statement, "default_transaction_read_only")).isEqualTo("on");
            assertThat(show(statement, "statement_timeout")).isEqualTo("5s");
        }
    }

    @Test
    void slowQueriesAreCancelled() {
        long start = System.nanoTime();
        assertThatThrownBy(() -> executor.execute("SELECT pg_sleep(30)"))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("timed out");
        assertThat((System.nanoTime() - start) / 1_000_000_000).isLessThan(10);
    }

    private static Connection connectAsReadOnlyUser() throws SQLException {
        return DriverManager.getConnection(jdbcUrl(), "readonly_user", "readonly_pass");
    }

    private static String show(Statement statement, String setting) throws SQLException {
        try (ResultSet rs = statement.executeQuery("SHOW " + setting)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
