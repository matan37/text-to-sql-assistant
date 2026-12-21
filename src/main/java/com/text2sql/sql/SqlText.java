package com.text2sql.sql;

import java.util.Locale;
import java.util.regex.Pattern;

public final class SqlText {

    private static final Pattern DOLLAR_QUOTED = Pattern.compile("\\$([A-Za-z_]\\w*)?\\$.*?\\$\\1\\$", Pattern.DOTALL);
    private static final Pattern STRING_LITERAL = Pattern.compile("'(?:[^']|'')*'");
    private static final Pattern LINE_COMMENT = Pattern.compile("--[^\\n]*");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern ORDER_BY = Pattern.compile("^order\\s+by\\b");

    private SqlText() {
    }

    /** Blanks comments and literals but keeps quoted names, so "pg_sleep" stays visible to checks. */
    public static String skeleton(String sql) {
        String s = BLOCK_COMMENT.matcher(sql).replaceAll(" ");
        s = LINE_COMMENT.matcher(s).replaceAll(" ");
        s = DOLLAR_QUOTED.matcher(s).replaceAll("''");
        s = STRING_LITERAL.matcher(s).replaceAll("''");
        // Locale.ROOT: in a Turkish locale "INSERT".toLowerCase() would give "ınsert".
        return s.replace('"', ' ').toLowerCase(Locale.ROOT);
    }

    /** Only an ORDER BY that sorts the final result, not one in a sub-query, CTE or window clause. */
    public static boolean hasTopLevelOrderBy(String sql) {
        String s = skeleton(sql);
        int depth = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0 && c == 'o'
                    && (i == 0 || !Character.isLetterOrDigit(s.charAt(i - 1)) && s.charAt(i - 1) != '_')
                    && ORDER_BY.matcher(s.substring(i, Math.min(s.length(), i + 20))).find()) {
                return true;
            }
        }
        return false;
    }
}
