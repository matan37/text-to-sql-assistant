package com.text2sql.ask;

import java.util.List;

/**
 * Outcome of one question. On failure {@code sql} is the last attempted query, {@code error} says
 * what went wrong and there are no rows.
 *
 * @param truncated true when the row cap was reached, so there may be more data
 */
public record AskResult(
        String question,
        boolean success,
        String sql,
        List<String> columns,
        List<List<Object>> rows,
        boolean truncated,
        List<Attempt> attempts,
        long durationMs,
        String error) {
}
