package com.text2sql.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** SqlValidator, LimitEnforcer and SqlText. */
class SqlGuardTest {

    private final SqlValidator validator = new SqlValidator();
    private final LimitEnforcer limitEnforcer = new LimitEnforcer();

    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO users (full_name) VALUES ('x')",
            "UPDATE products SET price = 0",
            "DELETE FROM orders",
            "DROP TABLE users",
            "TRUNCATE orders",
            "ALTER TABLE users ADD COLUMN x INT",
            "CREATE TABLE x (id INT)",
            "GRANT ALL ON users TO PUBLIC",
            "COPY users TO '/tmp/x'",
            "SELECT 1; DROP TABLE users",
            "SELECT 1 /* ; */ ; DELETE FROM users",
            "SELECT * INTO backup FROM users",
            "WITH d AS (DELETE FROM users RETURNING *) SELECT * FROM d",
            "SELECT * FROM users FOR UPDATE",
            "SELECT * FROM users FOR SHARE",
            "SELECT pg_sleep(100)",
            "SELECT \"pg_sleep\"(100)",
            "SELECT * FROM pg_catalog.pg_roles",
            "SELECT * FROM information_schema.tables",
            "SELECT set_config('statement_timeout', '0', false)",
            "SET statement_timeout = 0",
            "EXPLAIN ANALYZE SELECT 1",
            "SELECT FROM WHERE",
            "this is not sql",
            ""})
    void rejectsAnythingButASingleReadOnlySelect(String sql) {
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(SqlRejectedException.class);
    }

    /** Malformed SQL may be repaired by the LLM, so it must not count as a security violation. */
    @ParameterizedTest
    @ValueSource(strings = {"SELECT FROM WHERE", "this is not sql", "SELECT 1; SELECT 2"})
    void malformedSqlIsNotASecurityViolation(String sql) {
        assertThatThrownBy(() -> validator.validate(sql))
                .isInstanceOf(SqlRejectedException.class)
                .isNotInstanceOf(UnsafeSqlException.class);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SELECT 1; DROP TABLE users              | Bu asistan yalnızca veri okuyabilir.",
            "SELECT * FROM users FOR UPDATE          | Bu asistan yalnızca veri okuyabilir.",
            "SET statement_timeout = 0               | Bu asistan yalnızca veri okuyabilir.",
            "SELECT * FROM information_schema.tables | Bu asistan sistem tablolarına ve işlevlerine erişemez."})
    void securityViolationsCarryAMessageForTheUser(String sql, String message) {
        assertThatThrownBy(() -> validator.validate(sql))
                .isInstanceOfSatisfying(UnsafeSqlException.class,
                        e -> assertThat(e.userMessage()).isEqualTo(message));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT full_name AS owner FROM users",
            "SELECT * FROM users",
            "SELECT 'please; drop table users' AS harmless_text",
            "SELECT COUNT(*) FILTER (WHERE status = 'cancelled') FROM orders",
            "SELECT DISTINCT ON (category_id) name, price FROM products ORDER BY category_id, price DESC",
            "SELECT date_trunc('month', order_date)::date AS m, COUNT(*) FROM orders GROUP BY 1",
            "SELECT * FROM orders WHERE order_date >= DATE '2025-01-01' + INTERVAL '1 month'",
            "SELECT id, RANK() OVER (PARTITION BY category_id ORDER BY price DESC) FROM products",
            "WITH t AS (SELECT id FROM users) SELECT COUNT(*) FROM t",
            "SELECT id FROM users UNION SELECT id FROM orders",
            "SELECT id FROM users -- update later"})
    void acceptsReadOnlyQueries(String sql) {
        assertThatCode(() -> validator.validate(sql)).doesNotThrowAnyException();
    }

    @Test
    void detectsKeywordsUnderATurkishDefaultLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        try {
            assertThatThrownBy(() -> validator.validate("INSERT INTO users VALUES (1)"))
                    .hasMessageContaining("insert");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SELECT id FROM users                              | SELECT id FROM users LIMIT 100",
            "SELECT id FROM users LIMIT 5                      | SELECT id FROM users LIMIT 5",
            "SELECT id FROM users LIMIT 5000                   | SELECT id FROM users LIMIT 100",
            "SELECT id FROM users LIMIT ALL                    | SELECT id FROM users LIMIT 100",
            "SELECT id FROM users LIMIT 50 * 50                | SELECT id FROM users LIMIT 100",
            "SELECT id FROM users FETCH FIRST 7 ROWS ONLY      | SELECT id FROM users LIMIT 7",
            "SELECT id FROM users FETCH FIRST 9999 ROWS ONLY   | SELECT id FROM users LIMIT 100",
            "SELECT id FROM (SELECT id FROM users LIMIT 9) t   | SELECT id FROM (SELECT id FROM users LIMIT 9) t LIMIT 100",
            "SELECT id FROM users UNION SELECT id FROM orders  | SELECT id FROM users UNION SELECT id FROM orders LIMIT 100"})
    void alwaysBoundsTheOuterQuery(String sql, String expected) {
        assertThat(limitEnforcer.enforce(validator.validate(sql), 100)).isEqualTo(expected);
    }

    @Test
    void keepsOffsetWhenBoundingTheLimit() {
        assertThat(limitEnforcer.enforce(validator.validate("SELECT id FROM users LIMIT 500 OFFSET 20"), 100))
                .contains("LIMIT 100").contains("OFFSET 20");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SELECT id FROM users ORDER BY id                                     | true",
            "SELECT id FROM users order   by id LIMIT 3                           | true",
            "WITH t AS (SELECT id FROM users ORDER BY id) SELECT id FROM t        | false",
            "SELECT RANK() OVER (ORDER BY price) FROM products                    | false",
            "SELECT 'x order by y' FROM users                                     | false",
            "SELECT id FROM users                                                 | false"})
    void findsOnlyTopLevelOrderBy(String sql, boolean expected) {
        assertThat(SqlText.hasTopLevelOrderBy(sql)).isEqualTo(expected);
    }
}
