package com.text2sql.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.text2sql.ask.AskResult;
import com.text2sql.ask.AskService;
import com.text2sql.llm.LlmClient;
import com.text2sql.llm.LlmException;
import com.text2sql.sql.QueryExecutor;
import com.text2sql.sql.QueryResult;
import com.text2sql.sql.SqlText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Batch job of the "eval" profile: runs every question through the full pipeline and scores it. */
@Component
@Profile("eval")
public class EvalRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);

    private final AskService askService;
    private final QueryExecutor executor;
    private final LlmClient llm;
    private final ObjectMapper json;
    private final Path questionsFile;
    private final Path outputDir;
    private final int limit;

    public EvalRunner(AskService askService, QueryExecutor executor, LlmClient llm, ObjectMapper json,
            @Value("${eval.questions-file}") Path questionsFile,
            @Value("${eval.output-dir}") Path outputDir,
            @Value("${eval.limit}") int limit) {
        this.askService = askService;
        this.executor = executor;
        this.llm = llm;
        this.json = json;
        this.questionsFile = questionsFile;
        this.outputDir = outputDir;
        this.limit = limit;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        List<EvalQuestion> questions = json.readValue(questionsFile.toFile(), new TypeReference<>() { });
        if (limit > 0 && limit < questions.size()) {
            questions = questions.subList(0, limit);
        }
        List<EvalOutcome> outcomes = new ArrayList<>();
        for (EvalQuestion question : questions) {
            EvalOutcome outcome = evaluate(question);
            outcomes.add(outcome);
            log.info("[{}/{}] {} #{} {}", outcomes.size(), questions.size(),
                    outcome.correct() ? "OK   " : "WRONG", question.id(), question.question());
        }
        if (outcomes.stream().allMatch(EvalOutcome::llmError)) {
            throw new IllegalStateException("The LLM never answered, so there is nothing to report. "
                    + "Check that " + llm.description() + " is running.");
        }

        LocalDateTime now = LocalDateTime.now();
        String report = EvalReport.render(llm.description(), now, outcomes);
        Files.createDirectories(outputDir);
        String name = llm.description().replaceAll("[^A-Za-z0-9.]+", "-") + "_"
                + now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path file = Files.writeString(outputDir.resolve(name + ".md"), report);
        log.info("Report written to {}\n\n{}", file, report.substring(0, report.indexOf("## Wrong answers")));
    }

    EvalOutcome evaluate(EvalQuestion question) {
        QueryResult expected = executor.execute(question.sql());
        long start = System.nanoTime();
        AskResult answer;
        try {
            answer = askService.ask(question.question());
        } catch (LlmException e) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            return new EvalOutcome(question, false, 0, ms, null, true, e.getMessage());
        }
        String reason = null;
        if (!answer.success()) {
            reason = "No working query: " + answer.error();
        } else {
            boolean ordered = SqlText.hasTopLevelOrderBy(question.sql());
            QueryResult actual = new QueryResult(answer.columns(), answer.rows());
            if (!ResultComparator.matches(expected, actual, ordered)) {
                reason = "Different result: expected %d rows x %d columns, got %d x %d%s".formatted(
                        expected.rows().size(), expected.columns().size(),
                        actual.rows().size(), actual.columns().size(),
                        ordered ? " (row order matters)" : "");
            }
        }
        return new EvalOutcome(question, reason == null, answer.attempts().size(), answer.durationMs(),
                answer.sql(), false, reason);
    }
}
