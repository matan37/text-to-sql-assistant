package com.text2sql.llm;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.text2sql.config.LlmProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Any server that implements the OpenAI chat-completions API: OpenAI itself, LM Studio, vLLM,
 * llama.cpp server, Groq, OpenRouter, or Ollama's own /v1 endpoint.
 */
@Component
@ConditionalOnProperty(name = "llm.provider", havingValue = "openai-compatible")
public class OpenAiCompatibleClient implements LlmClient {

    private final LlmProperties props;
    private final RestClient rest;

    public OpenAiCompatibleClient(LlmProperties props, RestClient.Builder builder) {
        this.props = props;
        RestClient.Builder configured = builder
                .baseUrl(props.baseUrl())
                .requestFactory(HttpClients.requestFactory(props.timeout()));
        if (props.apiKey() != null && !props.apiKey().isBlank()) {
            configured = configured.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey());
        }
        this.rest = configured.build();
    }

    @Override
    public String complete(List<ChatMessage> messages) {
        Map<String, Object> body = Map.of(
                "model", props.model(),
                "messages", messages,
                "temperature", props.temperature());
        JsonNode response;
        try {
            response = rest.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            throw new LlmException("LLM request failed (" + props.baseUrl() + ", model "
                    + props.model() + "): " + e.getMessage(), e);
        }
        String content = response == null ? null
                : response.path("choices").path(0).path("message").path("content").asText(null);
        if (content == null || content.isBlank()) {
            throw new LlmException("LLM returned an empty answer");
        }
        return content;
    }

    @Override
    public String description() {
        return "openai-compatible / " + props.model();
    }
}
