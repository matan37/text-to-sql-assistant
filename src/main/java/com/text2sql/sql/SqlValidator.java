package com.text2sql.sql;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;
import org.springframework.stereotype.Component;

/**
 * First line of defence: accepts exactly one read-only SELECT (optionally with a WITH clause).
 * The database role is read-only as well, so this check exists to stop abuse before it reaches
 * PostgreSQL and to tell two cases apart: {@link UnsafeSqlException} for security violations, which
 * are final, and plain {@link SqlRejectedException} for malformed SQL, which the LLM may repair.
 */
@Component
public class SqlValidator {

    /** Never allowed outside literals, not even nested in a CTE or after a ';'. */
    private static final Pattern WRITES = Pattern.compile(
            "\\b(insert|update|delete|merge|truncate|drop|alter|create|grant|revoke|copy|into)\\b");

    /** Other commands; harmless as a column alias, so only checked where a statement starts. */
    private static final Pattern COMMANDS = Pattern.compile(
            "(?:^|;)\\s*(comment|call|do|vacuum|analyze|cluster|reindex|lock|listen|notify|unlisten|set|reset"
                    + "|execute|prepare|deallocate|refresh|discard|load|security|reassign|import)\\b");

    /** Row locking needs write access and can block other sessions. */
    private static final Pattern LOCKING = Pattern.compile("\\bfor\\s+(?:no\\s+key\\s+update|update|key\\s+share|share)\\b");

    /** System catalogs and functions that leak metadata, touch the server or change settings. */
    private static final Pattern SYSTEM_OBJECTS = Pattern.compile(
            "\\b(pg_\\w+|information_schema|set_config|current_setting|lo_\\w+|dblink\\w*|query_to_xml\\w*"
                    + "|table_to_xml\\w*|database_to_xml\\w*|txid_\\w+|version)\\b");

    public Select validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new SqlRejectedException("Empty query.");
        }
        // Security first, so that "SELECT 1; DROP TABLE users" counts as a violation, not a typo.
        String skeleton = SqlText.skeleton(sql);
        refuseIfFound(LOCKING, skeleton, UnsafeSqlException.READ_ONLY, "Row locking is not allowed: '%s'.");
        refuseIfFound(WRITES, skeleton, UnsafeSqlException.READ_ONLY,
                "Only read-only SELECT queries are allowed; found '%s'.");
        refuseIfFound(COMMANDS, skeleton, UnsafeSqlException.READ_ONLY,
                "Only read-only SELECT queries are allowed; found '%s'.");
        refuseIfFound(SYSTEM_OBJECTS, skeleton, UnsafeSqlException.NO_SYSTEM_ACCESS,
                "Access to system objects or functions is not allowed: '%s'.");

        if (skeleton.contains(";")) {
            throw new SqlRejectedException("Only a single statement is allowed (remove the ';').");
        }
        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql);
        } catch (JSQLParserException e) {
            throw new SqlRejectedException("Could not parse the SQL: " + firstLine(e));
        }
        if (statements == null || statements.size() != 1) {
            throw new SqlRejectedException("Exactly one SQL statement is required.");
        }
        Statement statement = statements.get(0);
        if (!(statement instanceof Select select)) {
            throw new SqlRejectedException("Only SELECT queries are allowed, got "
                    + statement.getClass().getSimpleName() + ".");
        }
        return select;
    }

    private static void refuseIfFound(Pattern pattern, String skeleton, String userMessage, String detail) {
        Matcher m = pattern.matcher(skeleton);
        if (m.find()) {
            String found = m.groupCount() > 0 ? m.group(1) : m.group();
            throw new UnsafeSqlException(userMessage, detail.formatted(found));
        }
    }

    private static String firstLine(JSQLParserException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        String msg = String.valueOf(cause.getMessage());
        int newline = msg.indexOf('\n');
        return newline > 0 ? msg.substring(0, newline) : msg;
    }
}
