package com.text2sql.eval;

/** {@code attempts} is 0 when the LLM did not answer; {@code reason} is null when correct. */
public record EvalOutcome(EvalQuestion question, boolean correct, int attempts, long durationMs,
        String generatedSql, boolean llmError, String reason) {
}
