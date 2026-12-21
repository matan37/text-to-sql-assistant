package com.text2sql.sql;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pulls the SQL statement out of an LLM answer that may contain markdown fences or prose. */
public final class SqlExtractor {

    private static final Pattern FENCED = Pattern.compile("```[ \\t]*(?:sql|postgresql|postgres)?[ \\t]*\\r?\\n?(.*?)```",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    /**
     * Includes write statements: otherwise "DELETE FROM t WHERE id IN (SELECT ...)" would be cut
     * down to its harmless-looking sub-query instead of being refused by the validator.
     */
    private static final Pattern STATEMENT_START = Pattern.compile(
            "\\b(?:select|with|insert\\s+into|update\\s+\\S+\\s+set|delete\\s+from|merge\\s+into|truncate"
                    + "|(?:drop|alter|create)\\s+(?:table|view|index|schema|database|role|user|function|sequence)"
                    + "|grant|revoke)\\b", Pattern.CASE_INSENSITIVE);

    private SqlExtractor() {
    }

    public static String extract(String llmAnswer) {
        if (llmAnswer == null || llmAnswer.isBlank()) {
            throw new SqlRejectedException("The model returned an empty answer.");
        }
        String text = llmAnswer;
        Matcher fenced = FENCED.matcher(text);
        if (fenced.find()) {
            text = fenced.group(1);
        } else {
            Matcher start = STATEMENT_START.matcher(text);
            if (start.find()) {
                text = text.substring(start.start());
            }
        }
        String sql = text.strip();
        while (sql.endsWith(";")) {
            sql = sql.substring(0, sql.length() - 1).strip();
        }
        if (sql.isEmpty()) {
            throw new SqlRejectedException("No SQL statement found in the model's answer.");
        }
        return sql;
    }
}
