package com.text2sql.eval;

/** The result of the reference query {@code sql} is the expected answer. */
public record EvalQuestion(int id, String language, String difficulty, String question, String sql) {
}
