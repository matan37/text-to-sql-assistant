package com.text2sql.sql;

/**
 * The SQL tried to do something this application never allows, such as writing data. Unlike other
 * rejections it is final: asking the LLM to "fix" it would only produce an unrelated query.
 */
public class UnsafeSqlException extends SqlRejectedException {

    public static final String READ_ONLY = "This assistant can only read data.";
    public static final String NO_SYSTEM_ACCESS = "This assistant cannot access system tables or functions.";

    private final String userMessage;

    /**
     * @param userMessage shown to the user as the answer
     * @param detail      technical reason, listed with the attempt
     */
    public UnsafeSqlException(String userMessage, String detail) {
        super(detail);
        this.userMessage = userMessage;
    }

    public String userMessage() {
        return userMessage;
    }
}
