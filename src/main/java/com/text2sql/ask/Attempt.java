package com.text2sql.ask;

/** One round trip to the LLM: the SQL it produced and, if that failed, why. */
public record Attempt(String sql, String error) {
}
