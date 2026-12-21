package com.text2sql.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LLM settings. Every value can be overridden by an environment variable (see application.yml),
 * so switching model or provider needs no code change.
 *
 * @param provider    "ollama" or "openai-compatible"
 * @param baseUrl     e.g. http://ollama:11434 or https://api.openai.com/v1
 * @param model       e.g. qwen2.5-coder:7b
 * @param apiKey      only used by the openai-compatible provider
 * @param timeout     read timeout for one completion (local CPU inference can be slow)
 * @param temperature 0 keeps the generated SQL as deterministic as possible
 */
@ConfigurationProperties("llm")
public record LlmProperties(
        String provider,
        String baseUrl,
        String model,
        String apiKey,
        Duration timeout,
        double temperature) {
}
