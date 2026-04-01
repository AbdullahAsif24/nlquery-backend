package com.project.nlquery.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.nlquery.dto.SchemaMetadata;
import com.project.nlquery.dto.SchemaRequest;
import com.project.nlquery.dto.SchemaResponse;
import com.project.nlquery.entity.SchemaSession;
import com.project.nlquery.repository.SchemaSessionRepository;
import com.project.nlquery.service.SchemaParserService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/schema")
@CrossOrigin(origins = "*")
public class SchemaController {

    private final SchemaParserService schemaParserService;
    private final SchemaSessionRepository schemaSessionRepository;
    private final ObjectMapper objectMapper;

    public SchemaController(SchemaParserService schemaParserService, SchemaSessionRepository schemaSessionRepository, ObjectMapper objectMapper) {
        this.schemaParserService = schemaParserService;
        this.schemaSessionRepository = schemaSessionRepository;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    public ResponseEntity<SchemaResponse> uploadSchema(@RequestBody SchemaRequest request) {
        try {
            SchemaMetadata metadata = schemaParserService.parseSchema(request.getSchema());
            String metadataJson = objectMapper.writeValueAsString(metadata);

            SchemaSession session = SchemaSession.builder()
                    .schemaText(request.getSchema())
                    .parsedTablesJson(metadataJson)
                    .build();

            SchemaSession savedSession = schemaSessionRepository.save(session);
            
            return ResponseEntity.ok(new SchemaResponse(savedSession.getId()));
        } catch (JsonProcessingException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/{sessionId}")
    public ResponseEntity<Map<String, Object>> getSchemaSession(@PathVariable UUID sessionId) {
        return schemaSessionRepository.findById(sessionId)
                .map(session -> {
                    try {
                        SchemaMetadata metadata = objectMapper.readValue(session.getParsedTablesJson(), SchemaMetadata.class);
                        Map<String, Object> response = new HashMap<>();
                        response.put("id", session.getId());
                        response.put("schemaText", session.getSchemaText());
                        response.put("parsedTables", metadata.getTables());
                        response.put("createdAt", session.getCreatedAt());
                        return new ResponseEntity<>(response, HttpStatus.OK);
                    } catch (JsonProcessingException e) {
                        return new ResponseEntity<Map<String, Object>>(HttpStatus.INTERNAL_SERVER_ERROR);
                    }
                })
                .orElse(new ResponseEntity<Map<String, Object>>(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/samples")
    public ResponseEntity<List<String>> getSamples() {
        return ResponseEntity.ok(List.of("ecommerce", "hr", "blog"));
    }

    @GetMapping("/samples/{name}")
    public ResponseEntity<String> getSampleSql(@PathVariable String name) {
        try {
            ClassPathResource resource = new ClassPathResource("samples/" + name + ".sql");
            if (!resource.exists()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sample not found");
            }
            String sql = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
            return ResponseEntity.ok(sql);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error reading sample file");
        }
    }
}
