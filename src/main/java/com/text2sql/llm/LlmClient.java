package com.text2sql.llm;

import java.util.List;

/**
 * A chat-completion backend. Implementations are selected with the {@code llm.provider} property;
 * adding a provider means adding one class.
 */
public interface LlmClient {

    /**
     * @return the assistant's reply text
     * @throws LlmException when the backend cannot be reached or returns an unusable answer
     */
    String complete(List<ChatMessage> messages);

    /** Human-readable "provider / model", shown in the UI and in evaluation reports. */
    String description();
}
