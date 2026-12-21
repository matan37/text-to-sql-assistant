package com.text2sql.eval;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import com.text2sql.sql.QueryResult;
import org.junit.jupiter.api.Test;

class ResultComparatorTest {

    private final QueryResult expected = result(List.of("city", "n"), row("Ankara", 3L), row("Bursa", 5L));

    @Test
    void ignoresColumnNamesAndColumnOrder() {
        assertThat(same(expected, result(List.of("total", "sehir"), row(3, "Ankara"), row(5, "Bursa")))).isTrue();
    }

    @Test
    void ignoresRowOrderUnlessOrdered() {
        QueryResult reversed = result(List.of("city", "n"), row("Bursa", 5L), row("Ankara", 3L));
        assertThat(ResultComparator.matches(expected, reversed, false)).isTrue();
        assertThat(ResultComparator.matches(expected, reversed, true)).isFalse();
        assertThat(ResultComparator.matches(expected, expected, true)).isTrue();
    }

    @Test
    void roundsNumbersToTwoDecimals() {
        QueryResult a = result(List.of("avg"), row(new BigDecimal("12.500000")));
        assertThat(same(a, result(List.of("avg"), row(12.5)))).isTrue();
        assertThat(same(a, result(List.of("avg"), row(new BigDecimal("12.49"))))).isFalse();
    }

    @Test
    void detectsValuesPairedWithTheWrongRow() {
        // Each column on its own has the right values, the rows do not.
        assertThat(same(expected, result(List.of("city", "n"), row("Ankara", 5L), row("Bursa", 3L)))).isFalse();
    }

    @Test
    void triesOtherMappingsWhenColumnsHoldTheSameValues() {
        QueryResult a = result(List.of("a", "b", "c"), row(1, 2, "x"), row(2, 1, "y"));
        QueryResult b = result(List.of("b", "a", "c"), row(2, 1, "x"), row(1, 2, "y"));
        assertThat(same(a, b)).isTrue();
    }

    @Test
    void countsDuplicateRows() {
        QueryResult a = result(List.of("x"), row(1), row(1), row(2));
        assertThat(same(a, result(List.of("x"), row(1), row(2), row(2)))).isFalse();
    }

    @Test
    void rejectsMissingOrExtraColumnsAndRows() {
        assertThat(same(expected, result(List.of("city"), row("Ankara"), row("Bursa")))).isFalse();
        assertThat(same(expected, result(List.of("city", "n"), row("Ankara", 3L)))).isFalse();
    }

    @Test
    void keepsNullZeroAndTextApart() {
        QueryResult nul = result(List.of("x"), row((Object) null));
        assertThat(same(nul, nul)).isTrue();
        assertThat(same(nul, result(List.of("x"), row(0)))).isFalse();
        assertThat(same(result(List.of("x"), row("1")), result(List.of("x"), row(1)))).isFalse();
    }

    private static boolean same(QueryResult a, QueryResult b) {
        return ResultComparator.matches(a, b, false);
    }

    private static List<Object> row(Object... values) {
        return Arrays.asList(values);
    }

    @SafeVarargs
    private static QueryResult result(List<String> columns, List<Object>... rows) {
        return new QueryResult(columns, List.of(rows));
    }
}
