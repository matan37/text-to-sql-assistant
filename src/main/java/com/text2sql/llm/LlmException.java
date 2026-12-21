package com.text2sql.llm;

/** The LLM backend failed (unreachable, timed out, malformed response). Not retried. */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
