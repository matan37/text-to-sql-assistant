package com.text2sql.eval;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;

/** Renders evaluation outcomes as Markdown. */
public final class EvalReport {

    private EvalReport() {
    }

    public static String render(String model, LocalDateTime time, List<EvalOutcome> outcomes) {
        StringBuilder md = new StringBuilder();
        md.append("# Evaluation report\n\n");
        md.append("- Model: `").append(model).append("`\n");
        md.append("- Date: ").append(time.truncatedTo(ChronoUnit.SECONDS)).append('\n');
        md.append("- Machine: ").append(System.getProperty("os.name")).append(", ")
                .append(Runtime.getRuntime().availableProcessors()).append(" CPU threads visible to the app\n\n");

        md.append("| Metric | Value |\n|---|---|\n");
        md.append("| **Accuracy** | **").append(ratio(outcomes, EvalOutcome::correct)).append("** |\n");
        md.append("| Correct without a retry | ")
                .append(ratio(outcomes, o -> o.correct() && o.attempts() == 1)).append(" |\n");
        md.append("| LLM errors (counted as wrong) | ")
                .append(outcomes.stream().filter(EvalOutcome::llmError).count()).append(" |\n");
        md.append(String.format(Locale.ROOT, "| Average attempts | %.2f |%n",
                outcomes.stream().filter(o -> !o.llmError()).mapToInt(EvalOutcome::attempts).average().orElse(0)));
        md.append(String.format(Locale.ROOT, "| Average time per question | %.1f s |%n%n",
                outcomes.stream().mapToLong(EvalOutcome::durationMs).average().orElse(0) / 1000));

        breakdown(md, "Difficulty", List.of("easy", "medium", "hard"), outcomes, o -> o.question().difficulty());
        breakdown(md, "Language", List.of("tr", "en"), outcomes, o -> o.question().language());

        List<EvalOutcome> wrong = outcomes.stream().filter(o -> !o.correct()).toList();
        md.append("## Wrong answers (").append(wrong.size()).append(")\n");
        for (EvalOutcome o : wrong) {
            md.append("\n### ").append(o.question().id()).append(". ").append(o.question().question()).append('\n');
            md.append("\nReason: ").append(o.reason().replaceAll("\\s+", " ")).append("\n\n");
            md.append("```sql\n-- expected\n").append(o.question().sql()).append('\n');
            if (o.generatedSql() != null) {
                md.append("-- generated\n").append(o.generatedSql()).append('\n');
            }
            md.append("```\n");
        }
        return md.toString().replace("\r\n", "\n");
    }

    private static void breakdown(StringBuilder md, String title, List<String> groups,
            List<EvalOutcome> outcomes, Function<EvalOutcome, String> key) {
        md.append("| ").append(title).append(" | Accuracy |\n|---|---|\n");
        for (String group : groups) {
            List<EvalOutcome> members = outcomes.stream().filter(o -> group.equals(key.apply(o))).toList();
            md.append("| ").append(group).append(" | ").append(ratio(members, EvalOutcome::correct)).append(" |\n");
        }
        md.append('\n');
    }

    private static String ratio(List<EvalOutcome> outcomes, Predicate<EvalOutcome> test) {
        long hits = outcomes.stream().filter(test).count();
        double percent = outcomes.isEmpty() ? 0 : 100.0 * hits / outcomes.size();
        return String.format(Locale.ROOT, "%d/%d (%.1f%%)", hits, outcomes.size(), percent);
    }
}
