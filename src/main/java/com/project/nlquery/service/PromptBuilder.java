package com.project.nlquery.service;

import org.springframework.stereotype.Service;

@Service
public class PromptBuilder {

    public String buildPrompt(String schemaText, String userQuestion) {
        return """
                You are an expert SQL assistant. Given the following database schema, generate a SQL query that answers the user's question.

                DATABASE SCHEMA:
                %s

                USER QUESTION:
                %s

                CRITICAL INSTRUCTIONS:
                - Respond with ONLY valid JSON. No markdown. No backticks. No explanation outside the JSON.
                - The JSON must have exactly two fields: "sql" and "explanation".
                - "sql": the complete, executable SQL query.
                - "explanation": a short plain-English explanation of what the query does.

                Example response format:
                {"sql":"SELECT * FROM users WHERE active = true;","explanation":"Retrieves all active users from the users table."}
                """.formatted(schemaText, userQuestion);
    }

    /**
     * Builds a corrective prompt that injects a validation error so the AI can fix
     * the hallucinated table/column name in a single retry.
     */
    public String buildRetryPrompt(String schemaText, String userQuestion, String validationError) {
        return """
                You are an expert SQL assistant. Given the following database schema, generate a SQL query that answers the user's question.

                DATABASE SCHEMA:
                %s

                USER QUESTION:
                %s

                IMPORTANT – your previous attempt contained an error:
                %s
                You MUST use only the table and column names that exist in the schema above. Do NOT invent names.

                CRITICAL INSTRUCTIONS:
                - Respond with ONLY valid JSON. No markdown. No backticks. No explanation outside the JSON.
                - The JSON must have exactly two fields: "sql" and "explanation".
                - "sql": the complete, executable SQL query.
                - "explanation": a short plain-English explanation of what the query does.

                Example response format:
                {"sql":"SELECT * FROM users WHERE active = true;","explanation":"Retrieves all active users from the users table."}
                """.formatted(schemaText, userQuestion, validationError);
    }
}
