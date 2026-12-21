package com.text2sql.sql;

import java.util.List;

/** A tabular result. Values are JSON-friendly: numbers, strings, booleans or null. */
public record QueryResult(List<String> columns, List<List<Object>> rows) {
}
