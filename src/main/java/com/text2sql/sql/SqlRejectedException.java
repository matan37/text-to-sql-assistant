package com.text2sql.sql;

/** The SQL never reached the database. The LLM may repair it, unless it is an {@link UnsafeSqlException}. */
public class SqlRejectedException extends RuntimeException {

    public SqlRejectedException(String message) {
        super(message);
    }
}
