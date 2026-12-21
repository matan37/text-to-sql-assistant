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
 * The database role is read-only as well, so this check exists to give the model a clear error
 * message and to stop obvious abuse before it reaches PostgreSQL.
 */
@Component
public class SqlValidator {

    /** Statement keywords that must never appear outside literals, even nested in a CTE. */
    private static final Pattern FORBIDDEN_KEYWORDS = Pattern.compile(
            "\\b(insert|update|delete|merge|upsert|truncate|drop|alter|create|grant|revoke|comment|copy|call|do"
                    + "|vacuum|analyze|cluster|reindex|lock|listen|notify|unlisten|set|reset|execute|prepare"
                    + "|deallocate|refresh|discard|load|into|security|owner)\\b");

    /** Row locking needs write access and can block other sessions. */
    private static final Pattern LOCKING = Pattern.compile("\\bfor\\s+(update|share|no\\s+key\\s+update|key\\s+share)\\b");

    /** System catalogs and functions that leak metadata, touch the server or change settings. */
    private static final Pattern FORBIDDEN_OBJECTS = Pattern.compile(
            "\\b(pg_\\w+|information_schema|set_config|current_setting|lo_\\w+|dblink\\w*|query_to_xml\\w*"
                    + "|table_to_xml\\w*|database_to_xml\\w*|txid_\\w+|version)\\b");

    public Select validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new SqlRejectedException("Empty query.");
        }
        String skeleton = SqlText.skeleton(sql);
        if (skeleton.contains(";")) {
            throw new SqlRejectedException("Only a single statement is allowed (remove the ';').");
        }
        rejectIfFound(LOCKING, skeleton, "Row locking (FOR UPDATE/SHARE) is not allowed.");
        rejectIfFound(FORBIDDEN_KEYWORDS, skeleton, "Only read-only SELECT queries are allowed; found keyword '%s'.");
        rejectIfFound(FORBIDDEN_OBJECTS, skeleton, "Access to system objects or functions is not allowed: '%s'.");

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

    private static void rejectIfFound(Pattern pattern, String skeleton, String message) {
        Matcher m = pattern.matcher(skeleton);
        if (m.find()) {
            throw new SqlRejectedException(message.formatted(m.group()));
        }
    }

    private static String firstLine(JSQLParserException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        String msg = String.valueOf(cause.getMessage());
        int newline = msg.indexOf('\n');
        return newline > 0 ? msg.substring(0, newline) : msg;
    }
}
