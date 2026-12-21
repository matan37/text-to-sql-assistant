package com.text2sql.ask;

import java.util.ArrayList;
import java.util.List;

import com.text2sql.config.QueryProperties;
import com.text2sql.llm.ChatMessage;
import com.text2sql.llm.LlmClient;
import com.text2sql.sql.LimitEnforcer;
import com.text2sql.sql.QueryExecutionException;
import com.text2sql.sql.QueryExecutor;
import com.text2sql.sql.QueryResult;
import com.text2sql.sql.SqlExtractor;
import com.text2sql.sql.SqlRejectedException;
import com.text2sql.sql.SqlValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** question -> LLM -> validate -> limit -> execute, sending errors back to the LLM for repair. */
@Service
public class AskService {

    private static final Logger log = LoggerFactory.getLogger(AskService.class);

    private final LlmClient llm;
    private final PromptBuilder prompts;
    private final SqlValidator validator;
    private final LimitEnforcer limitEnforcer;
    private final QueryExecutor executor;
    private final QueryProperties props;

    public AskService(LlmClient llm, PromptBuilder prompts, SqlValidator validator,
            LimitEnforcer limitEnforcer, QueryExecutor executor, QueryProperties props) {
        this.llm = llm;
        this.prompts = prompts;
        this.validator = validator;
        this.limitEnforcer = limitEnforcer;
        this.executor = executor;
        this.props = props;
    }

    /** @throws com.text2sql.llm.LlmException when the LLM itself is unavailable */
    public AskResult ask(String question) {
        long start = System.nanoTime();
        List<ChatMessage> messages = prompts.start(question);
        List<Attempt> attempts = new ArrayList<>();

        while (true) {
            String answer = llm.complete(messages);
            String sql = answer;
            try {
                sql = SqlExtractor.extract(answer);
                sql = limitEnforcer.enforce(validator.validate(sql), props.maxRows());
                QueryResult result = executor.execute(sql);
                attempts.add(new Attempt(sql, null));
                return new AskResult(question, true, sql, result.columns(), result.rows(),
                        result.rows().size() >= props.maxRows(), attempts, elapsedMs(start), null);
            } catch (SqlRejectedException | QueryExecutionException e) {
                attempts.add(new Attempt(sql, e.getMessage()));
                log.info("Attempt {} failed: {}", attempts.size(), e.getMessage());
                if (attempts.size() > props.maxRetries()) {
                    return new AskResult(question, false, sql, List.of(), List.of(), false,
                            attempts, elapsedMs(start), e.getMessage());
                }
                messages.add(ChatMessage.assistant(answer));
                messages.add(prompts.repair(e.getMessage()));
            }
        }
    }

    private static long elapsedMs(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
