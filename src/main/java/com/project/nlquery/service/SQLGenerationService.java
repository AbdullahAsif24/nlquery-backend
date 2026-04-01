package com.project.nlquery.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.nlquery.dto.SQLResult;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class SQLGenerationService {

    private final ChatClient chatClient;
    private final PromptBuilder promptBuilder;
    private final ObjectMapper objectMapper;

    public SQLGenerationService(ChatClient.Builder chatClientBuilder,
                                PromptBuilder promptBuilder,
                                ObjectMapper objectMapper) {
        this.chatClient = chatClientBuilder.build();
        this.promptBuilder = promptBuilder;
        this.objectMapper = objectMapper;
    }

    public SQLResult generate(String schemaText, String userQuestion, UUID sessionId) {
        String prompt = promptBuilder.buildPrompt(schemaText, userQuestion);
        return generateFromPrompt(prompt, sessionId);
    }

    /**
     * Calls the AI with a fully pre-built prompt string.
     * Used by QueryController for retry calls with the injected validation error.
     */
    public SQLResult generateFromPrompt(String prompt, UUID sessionId) {
        System.out.println("=== PROMPT ===\n" + prompt + "\n==============");
        String rawResponse = chatClient.prompt()
                .user(prompt)
                .call()
                .content();
        System.out.println("=== RESPONSE ===\n" + rawResponse + "\n================");

        try {
            String cleaned = rawResponse
                    .replaceAll("(?s)```json\\s*", "")
                    .replaceAll("(?s)```\\s*", "")
                    .trim();

            JsonNode node = objectMapper.readTree(cleaned);
            String sql = node.path("sql").asText();
            String explanation = node.path("explanation").asText();

            return new SQLResult(sql, explanation, sessionId, false);
        } catch (Exception e) {
            return new SQLResult(rawResponse, "Could not parse structured response from AI.", sessionId, false);
        }
    }
}

