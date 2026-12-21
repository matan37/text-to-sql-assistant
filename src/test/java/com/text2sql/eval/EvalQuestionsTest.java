package com.text2sql.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.text2sql.IntegrationTest;
import com.text2sql.ask.AskService;
import com.text2sql.config.QueryProperties;
import com.text2sql.sql.LimitEnforcer;
import com.text2sql.sql.QueryExecutor;
import com.text2sql.sql.QueryResult;
import com.text2sql.sql.SqlText;
import com.text2sql.sql.SqlValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;

/** Guards the evaluation set itself: a broken reference query would make the accuracy meaningless. */
class EvalQuestionsTest extends IntegrationTest {

    private static final Path QUESTIONS = Path.of("eval/questions.json");
    private static final Pattern LIMIT = Pattern.compile("LIMIT (\\d+)$");

    @Autowired QueryExecutor executor;
    @Autowired SqlValidator validator;
    @Autowired LimitEnforcer limitEnforcer;
    @Autowired QueryProperties props;
    @Autowired AskService askService;
    @Autowired ScriptedLlm llm;
    @Autowired ObjectMapper json;

    @Test
    void hasFiftyBalancedQuestions() throws IOException {
        List<EvalQuestion> questions = questions();
        assertThat(questions).hasSize(50);
        assertThat(questions).extracting(EvalQuestion::id).doesNotHaveDuplicates();
        assertThat(questions).extracting(EvalQuestion::question).doesNotHaveDuplicates();
        assertThat(questions).extracting(EvalQuestion::difficulty).containsOnly("easy", "medium", "hard");
        assertThat(questions).filteredOn(q -> q.language().equals("tr")).hasSize(25);
        assertThat(questions).filteredOn(q -> q.language().equals("en")).hasSize(25);
    }

    @Test
    void everyReferenceQueryGivesAUsableAnswer() throws IOException {
        for (EvalQuestion q : questions()) {
            QueryResult direct = executor.execute(q.sql());
            assertThat(direct.rows()).as("#%d returns rows", q.id()).isNotEmpty();
            assertThat(direct.rows().size()).as("#%d is not cut off", q.id()).isLessThan(props.maxRows());
            if (direct.rows().size() == 1 && direct.columns().size() == 1) {
                assertThat(direct.rows().get(0).get(0)).as("#%d is not trivially empty", q.id())
                        .isNotNull().isNotEqualTo(0L);
            }
            // The guard must neither reject the reference query nor change its result.
            QueryResult guarded = executor.execute(limitEnforcer.enforce(validator.validate(q.sql()), props.maxRows()));
            assertThat(ResultComparator.matches(direct, guarded, SqlText.hasTopLevelOrderBy(q.sql())))
                    .as("#%d survives the guard", q.id()).isTrue();
        }
    }

    /** A tie at the cut-off or in the order would let a correct query be scored as wrong. */
    @Test
    void topNQuestionsHaveNoTies() throws IOException {
        for (EvalQuestion q : questions()) {
            Matcher limit = LIMIT.matcher(q.sql());
            if (limit.find()) {
                int n = Integer.parseInt(limit.group(1));
                QueryResult oneMore = executor.execute(limit.replaceFirst("LIMIT " + (n + 1)));
                int sortColumn = oneMore.columns().size() - 1;
                assertThat(oneMore.rows()).as("#%d", q.id())
                        .extracting(row -> row.get(sortColumn)).doesNotHaveDuplicates();
            }
        }
    }

    @Test
    void scoresAnswersAndWritesAReport(@TempDir Path out) throws IOException {
        // #1 right, #2 wrong, #3 right after one repair, then the LLM stops answering (#4).
        llm.script("SELECT COUNT(id) AS toplam FROM users", "SELECT 7",
                "SELECT COUNT(*) FROM siparisler", "SELECT COUNT(*) FROM orders WHERE status = 'cancelled'");
        new EvalRunner(askService, executor, llm, json, QUESTIONS, out, 4).run(null);

        String report;
        try (Stream<Path> files = Files.list(out)) {
            report = Files.readString(files.findFirst().orElseThrow());
        }
        assertThat(report)
                .contains("| **Accuracy** | **2/4 (50.0%)** |")
                .contains("| Correct without a retry | 1/4 (25.0%) |")
                .contains("| LLM errors (counted as wrong) | 1 |")
                .contains("| tr | 2/2 (100.0%) |")
                .contains("## Wrong answers (2)");
    }

    @Test
    void refusesToReportWhenTheLlmNeverAnswered(@TempDir Path out) {
        llm.script();
        EvalRunner runner = new EvalRunner(askService, executor, llm, json, QUESTIONS, out, 2);
        assertThatThrownBy(() -> runner.run(null)).isInstanceOf(IllegalStateException.class);
        assertThat(out).isEmptyDirectory();
    }

    private List<EvalQuestion> questions() throws IOException {
        File file = QUESTIONS.toFile();
        return json.readValue(file, new TypeReference<>() { });
    }
}
