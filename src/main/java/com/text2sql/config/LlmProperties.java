package com.text2sql.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code temperature} 0 keeps the generated SQL as repeatable as possible. */
@ConfigurationProperties("llm")
public record LlmProperties(
        String provider,
        String baseUrl,
        String model,
        String apiKey,
        Duration timeout,
        double temperature) {
}
