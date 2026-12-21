package com.text2sql.sql;

/** Never retried: a "repaired" query would run but have nothing to do with the request. */
public class UnsafeSqlException extends SqlRejectedException {

    public static final String READ_ONLY = "This assistant can only read data.";
    public static final String NO_SYSTEM_ACCESS = "This assistant cannot access system tables or functions.";

    private final String userMessage;

    /** @param detail technical reason, listed with the attempt */
    public UnsafeSqlException(String userMessage, String detail) {
        super(detail);
        this.userMessage = userMessage;
    }

    public String userMessage() {
        return userMessage;
    }
}
