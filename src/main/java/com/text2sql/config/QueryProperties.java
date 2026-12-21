package com.text2sql.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limits applied to every generated query.
 *
 * @param maxRows        LIMIT that is added (or lowered to) on every query
 * @param timeoutSeconds JDBC query timeout; the database role has its own statement_timeout as well
 * @param maxRetries     how many times a failing query is sent back to the LLM for repair
 */
@ConfigurationProperties("query")
public record QueryProperties(int maxRows, int timeoutSeconds, int maxRetries) {
}
