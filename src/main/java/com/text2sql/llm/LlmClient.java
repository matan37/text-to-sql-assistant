package com.text2sql.llm;

import java.util.List;

/** Implementations are selected with the {@code llm.provider} property. */
public interface LlmClient {

    /** @throws LlmException when the backend cannot be reached or returns an unusable answer */
    String complete(List<ChatMessage> messages);

    /** "provider / model", shown in the UI and in evaluation reports. */
    String description();
}
