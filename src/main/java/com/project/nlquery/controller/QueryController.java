package com.project.nlquery.controller;

import com.project.nlquery.dto.QueryRequest;
import com.project.nlquery.dto.SQLResult;
import com.project.nlquery.dto.SchemaMetadata;
import com.project.nlquery.dto.ValidationResult;
import com.project.nlquery.entity.QueryRecord;
import com.project.nlquery.repository.QueryRecordRepository;
import com.project.nlquery.repository.SchemaSessionRepository;
import com.project.nlquery.service.AIServiceException;
import com.project.nlquery.service.PromptBuilder;
import com.project.nlquery.service.SQLGenerationService;
import com.project.nlquery.service.SchemaParserService;
import com.project.nlquery.service.SchemaValidator;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/query")
@CrossOrigin(origins = "*")
public class QueryController {

    private final SQLGenerationService sqlGenerationService;
    private final SchemaSessionRepository schemaSessionRepository;
    private final QueryRecordRepository queryRecordRepository;
    private final SchemaParserService schemaParserService;
    private final SchemaValidator schemaValidator;
    private final PromptBuilder promptBuilder;

    public QueryController(SQLGenerationService sqlGenerationService,
                           SchemaSessionRepository schemaSessionRepository,
                           QueryRecordRepository queryRecordRepository,
                           SchemaParserService schemaParserService,
                           SchemaValidator schemaValidator,
                           PromptBuilder promptBuilder) {
        this.sqlGenerationService = sqlGenerationService;
        this.schemaSessionRepository = schemaSessionRepository;
        this.queryRecordRepository = queryRecordRepository;
        this.schemaParserService = schemaParserService;
        this.schemaValidator = schemaValidator;
        this.promptBuilder = promptBuilder;
    }

    @PostMapping
    public ResponseEntity<?> generateSQL(@RequestBody QueryRequest request) {
        var session = schemaSessionRepository.findById(request.getSessionId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Session not found: " + request.getSessionId()));

        String schemaText = session.getSchemaText();

        // ── Step 1: First AI call ────────────────────────────────────────────
        SQLResult result;
        try {
            result = sqlGenerationService.generate(schemaText, request.getQuestion(), request.getSessionId());
        } catch (AIServiceException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "AI service unavailable: " + ex.getMessage()));
        }

        // ── Step 2: Parse schema and validate ───────────────────────────────
        SchemaMetadata schema = schemaParserService.parseSchema(schemaText);
        ValidationResult validation = schemaValidator.validate(schema, result.getSql());

        // ── Step 3: Retry once if validation failed ──────────────────────────
        if (!validation.isPassed()) {
            String retryPrompt = promptBuilder.buildRetryPrompt(
                    schemaText, request.getQuestion(), validation.getErrorMessage());

            try {
                result = sqlGenerationService.generateFromPrompt(retryPrompt, request.getSessionId());
            } catch (AIServiceException ex) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("error", "AI service unavailable: " + ex.getMessage()));
            }
            validation = schemaValidator.validate(schema, result.getSql());

            // ── Step 4: If retry also fails, return 400 ─────────────────────
            if (!validation.isPassed()) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", validation.getErrorMessage()));
            }
        }

        // ── Step 5: Validation passed — mark result and persist ──────────────
        result.setValidated(true);

        QueryRecord record = QueryRecord.builder()
                .sessionId(request.getSessionId())
                .question(request.getQuestion())
                .generatedSql(result.getSql())
                .explanation(result.getExplanation())
                .build();

        queryRecordRepository.save(record);

        return ResponseEntity.ok(result);
    }

    @GetMapping("/history/{sessionId}")
    public ResponseEntity<List<QueryRecord>> getHistory(@PathVariable UUID sessionId) {
        List<QueryRecord> history = queryRecordRepository.findBySessionIdOrderByCreatedAtDesc(sessionId);
        return ResponseEntity.ok(history);
    }
}
