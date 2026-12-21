package com.text2sql.sql;

/** The message is fed back to the LLM for repair. */
public class QueryExecutionException extends RuntimeException {

    public QueryExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
