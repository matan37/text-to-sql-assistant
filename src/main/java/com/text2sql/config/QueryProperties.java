package com.text2sql.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code timeoutSeconds} is the JDBC timeout; the database role has its own statement_timeout as well. */
@ConfigurationProperties("query")
public record QueryProperties(int maxRows, int timeoutSeconds, int maxRetries) {
}
