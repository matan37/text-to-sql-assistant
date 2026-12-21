package com.text2sql.sql;

/** The generated SQL failed a safety or syntax check and was never sent to the database. */
public class SqlRejectedException extends RuntimeException {

    public SqlRejectedException(String message) {
        super(message);
    }
}
