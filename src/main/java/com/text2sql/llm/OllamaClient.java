package com.text2sql.llm;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.text2sql.config.LlmProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Calls a local Ollama server through its /api/chat endpoint. */
@Component
@ConditionalOnProperty(name = "llm.provider", havingValue = "ollama", matchIfMissing = true)
public class OllamaClient implements LlmClient {

    private final LlmProperties props;
    private final RestClient rest;

    public OllamaClient(LlmProperties props, RestClient.Builder builder) {
        this.props = props;
        this.rest = builder
                .baseUrl(props.baseUrl())
                .requestFactory(HttpClients.requestFactory(props.timeout()))
                .build();
    }

    @Override
    public String complete(List<ChatMessage> messages) {
        Map<String, Object> body = Map.of(
                "model", props.model(),
                "messages", messages,
                "stream", false,
                "options", Map.of("temperature", props.temperature()));
        JsonNode response;
        try {
            response = rest.post()
                    .uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            throw new LlmException("Ollama request failed (" + props.baseUrl() + ", model "
                    + props.model() + "): " + e.getMessage(), e);
        }
        String content = response == null ? null : response.path("message").path("content").asText(null);
        if (content == null || content.isBlank()) {
            throw new LlmException("Ollama returned an empty answer");
        }
        return content;
    }

    @Override
    public String description() {
        return "ollama / " + props.model();
    }
}
