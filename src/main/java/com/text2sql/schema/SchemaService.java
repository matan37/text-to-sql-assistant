package com.text2sql.schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Describes the database for the prompt: tables, columns, comments, foreign keys and the values of
 * low-cardinality text columns (cities, statuses, ...). Read once from the catalog, then cached.
 */
@Service
public class SchemaService {

    /** Text columns with at most this many distinct values are listed in full. */
    private static final int MAX_LISTED_VALUES = 20;

    private final JdbcTemplate jdbc;
    private volatile String cached;

    public SchemaService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String describe() {
        if (cached == null) {
            cached = load();
        }
        return cached;
    }

    private String load() {
        // information_schema only shows what the read-only role may read.
        List<Map<String, Object>> columns = jdbc.queryForList("""
                SELECT c.table_name, c.column_name, c.data_type,
                       obj_description(t.oid, 'pg_class') AS table_comment,
                       col_description(t.oid, c.ordinal_position::int) AS column_comment
                FROM information_schema.columns c
                JOIN pg_class t ON t.relname = c.table_name AND t.relnamespace = 'public'::regnamespace
                WHERE c.table_schema = 'public'
                ORDER BY c.table_name, c.ordinal_position""");

        Map<String, StringBuilder> tables = new LinkedHashMap<>();
        for (Map<String, Object> row : columns) {
            String table = (String) row.get("table_name");
            String column = (String) row.get("column_name");
            StringBuilder text = tables.computeIfAbsent(table,
                    name -> new StringBuilder("Table " + name + comment(row.get("table_comment")) + "\n"));
            text.append("  ").append(column).append(' ').append(row.get("data_type"))
                    .append(comment(row.get("column_comment")));
            if ("text".equals(row.get("data_type"))) {
                text.append(listedValues(table, column));
            }
            text.append('\n');
        }

        String foreignKeys = String.join("\n", jdbc.queryForList("""
                SELECT format('  %s.%s -> %s.%s', con.conrelid::regclass, a.attname, con.confrelid::regclass, fa.attname)
                FROM pg_constraint con
                JOIN pg_attribute a ON a.attrelid = con.conrelid AND a.attnum = con.conkey[1]
                JOIN pg_attribute fa ON fa.attrelid = con.confrelid AND fa.attnum = con.confkey[1]
                WHERE con.contype = 'f' AND con.connamespace = 'public'::regnamespace
                ORDER BY 1""", String.class));

        return String.join("\n", tables.values()) + "\nForeign keys\n" + foreignKeys + "\n";
    }

    private String listedValues(String table, String column) {
        List<String> values = jdbc.queryForList("SELECT DISTINCT %s FROM %s WHERE %s IS NOT NULL ORDER BY 1 LIMIT %d"
                .formatted(quote(column), quote(table), quote(column), MAX_LISTED_VALUES + 1), String.class);
        if (values.isEmpty() || values.size() > MAX_LISTED_VALUES) {
            return "";
        }
        return values.stream()
                .map(value -> "'" + value.replace("'", "''") + "'")
                .collect(Collectors.joining(", ", " [values: ", "]"));
    }

    private static String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    private static String comment(Object comment) {
        return comment == null ? "" : " -- " + comment;
    }
}
