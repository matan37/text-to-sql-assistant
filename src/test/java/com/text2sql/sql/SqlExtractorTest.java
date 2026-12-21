package com.text2sql.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SqlExtractorTest {

    @Test
    void readsFencedBlockAndDropsTrailingSemicolon() {
        assertThat(SqlExtractor.extract("Here you go:\n```sql\nSELECT 1;\n```\nHope it helps"))
                .isEqualTo("SELECT 1");
    }

    @Test
    void skipsProseBeforeUnfencedSql() {
        assertThat(SqlExtractor.extract("Sorgu: WITH t AS (SELECT 1) SELECT * FROM t;"))
                .isEqualTo("WITH t AS (SELECT 1) SELECT * FROM t");
    }

    @Test
    void keepsMultipleStatementsSoTheValidatorCanRejectThem() {
        assertThat(SqlExtractor.extract("```sql\nSELECT 1; DROP TABLE users;\n```"))
                .isEqualTo("SELECT 1; DROP TABLE users");
    }

    @Test
    void keepsTheWriteStatementAroundASubQuery() {
        assertThat(SqlExtractor.extract("Tabii: DELETE FROM users WHERE id IN (SELECT id FROM users)"))
                .startsWith("DELETE FROM users");
    }

    @Test
    void rejectsEmptyAnswers() {
        assertThatThrownBy(() -> SqlExtractor.extract("  ")).isInstanceOf(SqlRejectedException.class);
        assertThatThrownBy(() -> SqlExtractor.extract("```sql\n```")).isInstanceOf(SqlRejectedException.class);
    }
}
