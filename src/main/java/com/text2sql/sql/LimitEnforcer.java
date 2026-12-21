package com.text2sql.sql;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.statement.select.Fetch;
import net.sf.jsqlparser.statement.select.Limit;
import net.sf.jsqlparser.statement.select.Select;
import org.springframework.stereotype.Component;

/**
 * Makes sure the outermost query returns at most {@code maxRows} rows: adds a LIMIT when there is
 * none and lowers a larger (or non-literal) one. Works on the parsed tree, not on text.
 */
@Component
public class LimitEnforcer {

    public String enforce(Select select, int maxRows) {
        Fetch fetch = select.getFetch();
        if (fetch != null) {
            // FETCH FIRST n ROWS ONLY: replace with an equivalent, bounded LIMIT.
            long requested = literalValue(fetch.getExpression());
            select.setFetch(null);
            select.setLimit(new Limit().withRowCount(new LongValue(bounded(requested, maxRows))));
            return select.toString();
        }
        Limit limit = select.getLimit();
        if (limit == null) {
            select.setLimit(new Limit().withRowCount(new LongValue(maxRows)));
        } else {
            long requested = literalValue(limit.getRowCount());
            limit.setRowCount(new LongValue(bounded(requested, maxRows)));
        }
        return select.toString();
    }

    private static long bounded(long requested, int maxRows) {
        return requested < 0 ? maxRows : Math.min(requested, maxRows);
    }

    /** -1 when the value is missing, LIMIT ALL, or not a plain number. */
    private static long literalValue(Expression expression) {
        if (expression instanceof LongValue value) {
            return value.getValue();
        }
        return -1;
    }
}
