package com.text2sql.eval;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.text2sql.sql.QueryResult;

/**
 * Decides whether two results hold the same data.
 * <ul>
 *   <li>Column names and column order are ignored.</li>
 *   <li>Row order is ignored unless {@code ordered} is set. Duplicate rows still count.</li>
 *   <li>Numbers are compared after rounding to 2 decimals, so 12.5 equals 12.500000.</li>
 *   <li>Missing or extra columns or rows make the results different.</li>
 * </ul>
 */
public final class ResultComparator {

    private static final Comparator<List<String>> ROW_ORDER = (a, b) -> {
        for (int i = 0; i < a.size(); i++) {
            int c = a.get(i).compareTo(b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    };

    private ResultComparator() {
    }

    public static boolean matches(QueryResult expected, QueryResult actual, boolean ordered) {
        int width = expected.columns().size();
        if (width != actual.columns().size() || expected.rows().size() != actual.rows().size()) {
            return false;
        }
        List<List<String>> want = normalize(expected.rows());
        List<List<String>> got = normalize(actual.rows());

        // For each expected column, the actual columns that hold the same values.
        List<List<Integer>> candidates = new ArrayList<>();
        for (int i = 0; i < width; i++) {
            List<String> column = column(want, i, ordered);
            List<Integer> same = new ArrayList<>();
            for (int j = 0; j < width; j++) {
                if (column.equals(column(got, j, ordered))) {
                    same.add(j);
                }
            }
            candidates.add(same);
        }
        return tryMappings(want, got, candidates, new ArrayList<>(), ordered);
    }

    /** Tries every assignment of actual columns to expected ones until whole rows match. */
    private static boolean tryMappings(List<List<String>> want, List<List<String>> got,
            List<List<Integer>> candidates, List<Integer> mapping, boolean ordered) {
        if (mapping.size() == candidates.size()) {
            List<List<String>> projected = new ArrayList<>();
            for (List<String> row : got) {
                projected.add(mapping.stream().map(row::get).toList());
            }
            return arrange(want, ordered).equals(arrange(projected, ordered));
        }
        for (int candidate : candidates.get(mapping.size())) {
            if (!mapping.contains(candidate)) {
                mapping.add(candidate);
                if (tryMappings(want, got, candidates, mapping, ordered)) {
                    return true;
                }
                mapping.removeLast();
            }
        }
        return false;
    }

    private static List<List<String>> arrange(List<List<String>> rows, boolean ordered) {
        return ordered ? rows : rows.stream().sorted(ROW_ORDER).toList();
    }

    private static List<String> column(List<List<String>> rows, int index, boolean ordered) {
        var values = rows.stream().map(row -> row.get(index));
        return ordered ? values.toList() : values.sorted().toList();
    }

    private static List<List<String>> normalize(List<List<Object>> rows) {
        return rows.stream()
                .map(row -> row.stream().map(ResultComparator::normalize).toList())
                .toList();
    }

    private static String normalize(Object value) {
        if (value == null) {
            return "null:";
        }
        if (value instanceof Number number) {
            try {
                return "n:" + new BigDecimal(number.toString()).setScale(2, RoundingMode.HALF_UP).toPlainString();
            } catch (NumberFormatException e) { // NaN, Infinity
                return "n:" + number;
            }
        }
        return "s:" + value.toString().strip();
    }
}
