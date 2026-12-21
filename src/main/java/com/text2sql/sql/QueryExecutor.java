package com.text2sql.sql;

import java.sql.Array;
import java.sql.Connection;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import com.text2sql.config.QueryProperties;
import org.springframework.stereotype.Component;

/**
 * Runs SQL with the read-only DataSource inside a read-only transaction that is always rolled back,
 * with a JDBC timeout and a row cap on top of the database role's own limits.
 */
@Component
public class QueryExecutor {

    // PostgreSQL SQLSTATE codes
    private static final String QUERY_CANCELED = "57014";
    private static final String READ_ONLY_TRANSACTION = "25006";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    private final DataSource dataSource;
    private final QueryProperties props;

    public QueryExecutor(DataSource dataSource, QueryProperties props) {
        this.dataSource = dataSource;
        this.props = props;
    }

    public QueryResult execute(String sql) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            connection.setReadOnly(true);
            try (Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(props.timeoutSeconds());
                statement.setMaxRows(props.maxRows());
                try (ResultSet rs = statement.executeQuery(sql)) {
                    return read(rs);
                }
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            if (QUERY_CANCELED.equals(e.getSQLState())) {
                throw new QueryExecutionException(
                        "Query timed out after " + props.timeoutSeconds() + " seconds; write a cheaper query.", e);
            }
            if (READ_ONLY_TRANSACTION.equals(e.getSQLState()) || INSUFFICIENT_PRIVILEGE.equals(e.getSQLState())) {
                // The database caught what the validator missed, e.g. a function that writes.
                throw new UnsafeSqlException(UnsafeSqlException.READ_ONLY, e.getMessage());
            }
            throw new QueryExecutionException(e.getMessage(), e);
        }
    }

    private static QueryResult read(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int count = meta.getColumnCount();
        List<String> columns = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            columns.add(meta.getColumnLabel(i));
        }
        List<List<Object>> rows = new ArrayList<>();
        while (rs.next()) {
            List<Object> row = new ArrayList<>(count);
            for (int i = 1; i <= count; i++) {
                row.add(toJsonValue(rs.getObject(i)));
            }
            rows.add(row);
        }
        return new QueryResult(columns, rows);
    }

    private static Object toJsonValue(Object value) throws SQLException {
        if (value == null || value instanceof Number || value instanceof String || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime().toString();
        }
        if (value instanceof Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof Time time) {
            return time.toLocalTime().toString();
        }
        if (value instanceof Array array) {
            return Arrays.deepToString((Object[]) array.getArray());
        }
        return value.toString();
    }
}
