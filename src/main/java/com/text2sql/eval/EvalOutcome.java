package com.text2sql.eval;

/**
 * Result of one evaluated question.
 *
 * @param attempts number of SQL attempts; 0 when the LLM did not answer
 * @param llmError true when the LLM was unavailable, so nothing was learned about its SQL
 * @param reason   why the answer is wrong, null when correct
 */
public record EvalOutcome(EvalQuestion question, boolean correct, int attempts, long durationMs,
        String generatedSql, boolean llmError, String reason) {
}
