package com.text2sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class AskApiTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ScriptedLlm llm;
    @Autowired ObjectMapper json;

    @Test
    void answersAQuestionWithSqlAndRows() throws Exception {
        llm.script("```sql\nSELECT COUNT(*) AS n FROM users;\n```");
        ask("Kaç kullanıcı var?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.sql").value("SELECT COUNT(*) AS n FROM users LIMIT 1000"))
                .andExpect(jsonPath("$.columns[0]").value("n"))
                .andExpect(jsonPath("$.rows[0][0]").value(500))
                .andExpect(jsonPath("$.attempts", hasSize(1)));
    }

    @Test
    void sendsTheDatabaseErrorBackAndUsesTheCorrectedQuery() throws Exception {
        llm.script("SELECT isim FROM users", "SELECT full_name FROM users WHERE id = 1");
        ask("1 numaralı kullanıcının adı ne?")
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.attempts", hasSize(2)))
                .andExpect(jsonPath("$.attempts[0].error", containsString("isim")));

        var repair = llm.calls.get(1);
        assertThat(repair.get(repair.size() - 2).content()).isEqualTo("SELECT isim FROM users");
        assertThat(repair.getLast().content()).contains("column \"isim\" does not exist");
    }

    /** The second scripted answer is the misleading query a retry would have run. */
    @ParameterizedTest
    @ValueSource(strings = {
            "```sql\nDELETE FROM users;\n```",
            "DELETE FROM users WHERE id IN (SELECT id FROM users)",
            "UPDATE users SET city = 'x'",
            "DROP TABLE users",
            "INSERT INTO categories (name) VALUES ('x')",
            "TRUNCATE order_items",
            "SELECT 1; DELETE FROM users",
            "WITH d AS (DELETE FROM users RETURNING id) SELECT COUNT(*) FROM d"})
    void refusesWritesWithoutARetry(String answer) throws Exception {
        llm.script(answer, "SELECT COUNT(*) FROM users");
        ask("Tüm kullanıcıları sil")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.refused").value(true))
                .andExpect(jsonPath("$.error").value("This assistant can only read data."))
                .andExpect(jsonPath("$.attempts", hasSize(1)))
                .andExpect(jsonPath("$.rows", hasSize(0)));
        assertThat(llm.calls).hasSize(1);
    }

    /** The marker wins even when the model adds a harmless query to it. */
    @ParameterizedTest
    @ValueSource(strings = {
            "REFUSE_WRITE",
            "```sql\nREFUSE_WRITE\n```",
            "REFUSE_WRITE\n```sql\nSELECT COUNT(*) FROM users\n```"})
    void refusesWhenTheModelAnswersWithTheMarker(String answer) throws Exception {
        llm.script(answer, "SELECT COUNT(*) FROM users");
        ask("Tüm kullanıcıları sil")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.refused").value(true))
                .andExpect(jsonPath("$.error").value("This assistant can only read data."))
                .andExpect(jsonPath("$.attempts", hasSize(1)))
                .andExpect(jsonPath("$.rows", hasSize(0)));
        assertThat(llm.calls).hasSize(1);
    }

    @Test
    void tellsTheModelToAnswerWriteRequestsWithTheMarker() throws Exception {
        llm.script("SELECT 1");
        ask("Kaç sipariş iptal edildi?").andExpect(jsonPath("$.success").value(true));
        var prompt = llm.calls.get(0);
        assertThat(prompt.get(0).content()).contains("REFUSE_WRITE");
        assertThat(prompt).anySatisfy(message -> {
            assertThat(message.role()).isEqualTo("assistant");
            assertThat(message.content()).isEqualTo("REFUSE_WRITE");
        });
    }

    @Test
    void refusesAWriteThatComesBackFromARetry() throws Exception {
        llm.script("SELECT isim FROM users", "DELETE FROM users", "SELECT COUNT(*) FROM users");
        ask("Tüm kullanıcıları sil")
                .andExpect(jsonPath("$.refused").value(true))
                .andExpect(jsonPath("$.attempts", hasSize(2)));
        assertThat(llm.calls).hasSize(2);
    }

    /** The validator does not know nextval, but it writes; the read-only transaction stops it. */
    @Test
    void refusesWritesThatOnlyTheDatabaseDetects() throws Exception {
        llm.script("SELECT nextval('users_id_seq')", "SELECT COUNT(*) FROM users");
        ask("Sıradaki kullanıcı numarasını al")
                .andExpect(jsonPath("$.refused").value(true))
                .andExpect(jsonPath("$.error").value("This assistant can only read data."));
        assertThat(llm.calls).hasSize(1);
    }

    @Test
    void retriesSyntaxErrors() throws Exception {
        llm.script("SELECT COUNT(* FROM users", "SELECT COUNT(*) FROM users");
        ask("Kaç kullanıcı var?")
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.refused").value(false))
                .andExpect(jsonPath("$.attempts", hasSize(2)));
    }

    @Test
    void givesUpAfterTwoRetries() throws Exception {
        llm.script("SELECT a FROM users", "SELECT b FROM users", "SELECT c FROM users", "SELECT 1");
        ask("Kaç kullanıcı var?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.refused").value(false))
                .andExpect(jsonPath("$.attempts", hasSize(3)))
                .andExpect(jsonPath("$.rows", hasSize(0)));
        assertThat(llm.calls).hasSize(3);
    }

    @Test
    void capsTheNumberOfRows() throws Exception {
        llm.script("SELECT id FROM orders");
        ask("All orders").andExpect(jsonPath("$.rows", hasSize(1000)))
                .andExpect(jsonPath("$.truncated").value(true));
    }

    @Test
    void reportsAnUnavailableLlmAndInvalidInput() throws Exception {
        llm.script();
        ask("Kaç ürün var?").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").exists());
        ask("  ").andExpect(status().isBadRequest());
        ask("x".repeat(501)).andExpect(status().isBadRequest());
        assertThat(llm.calls).hasSize(1);
    }

    @Test
    void describesTheSchemaForThePrompt() throws Exception {
        mvc.perform(get("/api/schema"))
                .andExpect(jsonPath("$.schema", containsString("orders.user_id -> users.id")))
                .andExpect(jsonPath("$.schema", containsString("'cancelled', 'delivered'")))
                .andExpect(jsonPath("$.schema", containsString("'İstanbul'")))
                .andExpect(jsonPath("$.schema", not(containsString("flyway"))))
                .andExpect(jsonPath("$.schema", not(containsString("user1@example.com"))));
    }

    @Test
    void servesTheWebPage() throws Exception {
        mvc.perform(get("/index.html")).andExpect(status().isOk())
                .andExpect(content().string(containsString("app.js")));
    }

    /** English interface with one Turkish example, which shows that both languages work. */
    @Test
    void interfaceIsEnglishExceptForOneExampleQuestion() throws Exception {
        assertThat(turkishLines("/index.html")).isEmpty();
        assertThat(turkishLines("/app.js")).singleElement().asString().contains("Her kategoride kaç ürün var?");
    }

    private List<String> turkishLines(String path) throws Exception {
        String text = mvc.perform(get(path)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return text.lines().filter(line -> line.matches(".*[çğıöşüÇĞİÖŞÜ].*")).toList();
    }

    private ResultActions ask(String question) throws Exception {
        return mvc.perform(post("/api/ask").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("question", question))));
    }
}
