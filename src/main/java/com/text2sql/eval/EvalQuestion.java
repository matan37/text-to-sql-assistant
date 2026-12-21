package com.text2sql.eval;

/**
 * One entry of eval/questions.json.
 *
 * @param language   "tr" or "en"
 * @param difficulty "easy", "medium" or "hard"
 * @param sql        reference query; its result is the expected answer
 */
public record EvalQuestion(int id, String language, String difficulty, String question, String sql) {
}
