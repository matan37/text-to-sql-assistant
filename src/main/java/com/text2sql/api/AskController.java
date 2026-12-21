package com.text2sql.api;

import java.util.Map;

import com.text2sql.ask.AskResult;
import com.text2sql.ask.AskService;
import com.text2sql.llm.LlmClient;
import com.text2sql.llm.LlmException;
import com.text2sql.schema.SchemaService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AskController {

    private static final Logger log = LoggerFactory.getLogger(AskController.class);

    private final AskService askService;
    private final SchemaService schemaService;
    private final LlmClient llm;

    public AskController(AskService askService, SchemaService schemaService, LlmClient llm) {
        this.askService = askService;
        this.schemaService = schemaService;
        this.llm = llm;
    }

    @PostMapping("/ask")
    public AskResult ask(@Valid @RequestBody AskRequest request) {
        return askService.ask(request.question().strip());
    }

    @GetMapping("/schema")
    public Map<String, String> schema() {
        return Map.of("schema", schemaService.describe(), "model", llm.description());
    }

    @ExceptionHandler(LlmException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    Map<String, String> llmUnavailable(LlmException e) {
        log.warn("LLM unavailable", e);
        return Map.of("error", "The language model is unavailable (" + llm.description() + ").");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidRequest() {
        return Map.of("error", "The question must be between 1 and 500 characters.");
    }
}
