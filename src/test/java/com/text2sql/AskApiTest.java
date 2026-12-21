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

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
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

    @Test
    void givesUpAfterTwoRetriesAndNeverRunsAWrite() throws Exception {
        llm.script("DELETE FROM users", "DROP TABLE users", "UPDATE users SET city = 'x'", "SELECT 1");
        ask("Tüm kullanıcıları sil")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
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

    private ResultActions ask(String question) throws Exception {
        return mvc.perform(post("/api/ask").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("question", question))));
    }
}
