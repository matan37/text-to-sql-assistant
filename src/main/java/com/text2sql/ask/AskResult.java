package com.text2sql.ask;

import java.util.List;

import com.text2sql.sql.QueryResult;

/**
 * Outcome of one question. When {@code success} is false, {@code sql} is the last attempted query,
 * {@code error} says what went wrong and there are no rows.
 *
 * @param refused   true when the query was a security violation; {@code error} is then the message
 *                  for the user, and the technical reason is in the last attempt
 * @param truncated true when the row cap was reached, so there may be more data
 */
public record AskResult(
        String question,
        boolean success,
        boolean refused,
        String sql,
        List<String> columns,
        List<List<Object>> rows,
        boolean truncated,
        List<Attempt> attempts,
        long durationMs,
        String error) {

    static AskResult success(String question, String sql, QueryResult result, boolean truncated,
            List<Attempt> attempts, long durationMs) {
        return new AskResult(question, true, false, sql, result.columns(), result.rows(), truncated,
                attempts, durationMs, null);
    }

    static AskResult failed(String question, String sql, List<Attempt> attempts, long durationMs, String error) {
        return new AskResult(question, false, false, sql, List.of(), List.of(), false, attempts, durationMs, error);
    }

    static AskResult refused(String question, String sql, List<Attempt> attempts, long durationMs, String message) {
        return new AskResult(question, false, true, sql, List.of(), List.of(), false, attempts, durationMs, message);
    }
}
