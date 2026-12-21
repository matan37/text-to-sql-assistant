package com.text2sql;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.text2sql.llm.ChatMessage;
import com.text2sql.llm.LlmClient;
import com.text2sql.llm.LlmException;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Whole application on a real PostgreSQL (embedded, no Docker needed) with a scripted LLM. */
@SpringBootTest(properties = {"llm.provider=scripted", "query.timeout-seconds=2"})
@AutoConfigureMockMvc
@Import(IntegrationTest.ScriptedLlmConfig.class)
public abstract class IntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();

    private static EmbeddedPostgres startPostgres() {
        try {
            // Fixed locale: initdb fails on Windows when the system locale name is not ASCII ("Türkiye").
            return EmbeddedPostgres.builder().setLocaleConfig("locale", "C").start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    protected static String jdbcUrl() {
        return "jdbc:postgresql://localhost:" + POSTGRES.getPort() + "/postgres";
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", IntegrationTest::jdbcUrl);
        registry.add("spring.flyway.url", IntegrationTest::jdbcUrl);
        registry.add("spring.flyway.user", () -> "postgres");
        registry.add("spring.flyway.password", () -> "postgres");
    }

    /** Returns queued answers and records the conversations it was sent. */
    public static class ScriptedLlm implements LlmClient {

        public final Deque<String> answers = new ArrayDeque<>();
        public final List<List<ChatMessage>> calls = new ArrayList<>();

        public void script(String... next) {
            answers.clear();
            calls.clear();
            answers.addAll(List.of(next));
        }

        @Override
        public String complete(List<ChatMessage> messages) {
            calls.add(List.copyOf(messages));
            if (answers.isEmpty()) {
                throw new LlmException("no scripted answer left");
            }
            return answers.poll();
        }

        @Override
        public String description() {
            return "scripted / test";
        }
    }

    @TestConfiguration
    static class ScriptedLlmConfig {
        @Bean
        ScriptedLlm scriptedLlm() {
            return new ScriptedLlm();
        }
    }
}
