package com.text2sql.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.text2sql.config.LlmProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** Checks both providers against a local HTTP server that records the request. */
class LlmClientsTest {

    private static final List<ChatMessage> MESSAGES = List.of(ChatMessage.user("Kaç şehir var?"));

    private HttpServer server;
    private String path;
    private String authorization;
    private JsonNode request;
    private int status = 200;
    private String response;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            path = exchange.getRequestURI().getPath();
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            request = new ObjectMapper().readTree(exchange.getRequestBody());
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void ollamaUsesTheConfiguredModel() {
        response = "{\"message\": {\"role\": \"assistant\", \"content\": \"SELECT 1\"}}";
        assertThat(new OllamaClient(props("", ""), RestClient.builder()).complete(MESSAGES)).isEqualTo("SELECT 1");
        assertThat(path).isEqualTo("/api/chat");
        assertThat(request.path("model").asText()).isEqualTo("small-model");
        assertThat(request.path("stream").asBoolean(true)).isFalse();
        assertThat(request.path("messages").path(0).path("content").asText()).isEqualTo("Kaç şehir var?");
    }

    @Test
    void openAiCompatibleSendsTheKeyAndReadsTheFirstChoice() {
        response = "{\"choices\": [{\"message\": {\"content\": \"SELECT 2\"}}]}";
        assertThat(new OpenAiCompatibleClient(props("/v1", "test-key"), RestClient.builder()).complete(MESSAGES))
                .isEqualTo("SELECT 2");
        assertThat(path).isEqualTo("/v1/chat/completions");
        assertThat(authorization).isEqualTo("Bearer test-key");
        assertThat(request.path("model").asText()).isEqualTo("small-model");
    }

    @Test
    void turnsHttpErrorsAndEmptyAnswersIntoLlmException() {
        OllamaClient client = new OllamaClient(props("", ""), RestClient.builder());
        response = "{}";
        assertThatThrownBy(() -> client.complete(MESSAGES)).isInstanceOf(LlmException.class);
        status = 404;
        response = "{\"error\": \"model not found\"}";
        assertThatThrownBy(() -> client.complete(MESSAGES)).isInstanceOf(LlmException.class)
                .hasMessageContaining("model not found");
    }

    private LlmProperties props(String basePath, String apiKey) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + basePath;
        return new LlmProperties("any", url, "small-model", apiKey, Duration.ofSeconds(5), 0);
    }
}
