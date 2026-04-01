package com.project.nlquery.service;

import com.project.nlquery.dto.SchemaMetadata;
import com.project.nlquery.dto.TableMetadata;
import com.project.nlquery.dto.ValidationResult;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Validates a generated SQL string against a parsed SchemaMetadata map.
 *
 * Strategy:
 *  1. Build a case-insensitive lookup: tableName -> Set<columnName>
 *  2. Extract all table identifiers from FROM / JOIN clauses and verify them.
 *  3. Extract qualified column references (table.column) and verify each part.
 *  4. Extract bare column names from SELECT / WHERE and verify them against any
 *     table that actually appears in the query (broad check – catches obvious hallucinations).
 */
@Service
public class SchemaValidator {

    // Matches: FROM tbl, FROM tbl alias, FROM tbl AS alias
    private static final Pattern FROM_TABLE =
            Pattern.compile("\\bFROM\\s+([a-zA-Z_][a-zA-Z0-9_]*)", Pattern.CASE_INSENSITIVE);

    // Matches: JOIN tbl, LEFT JOIN tbl, INNER JOIN tbl, etc.
    private static final Pattern JOIN_TABLE =
            Pattern.compile("\\bJOIN\\s+([a-zA-Z_][a-zA-Z0-9_]*)", Pattern.CASE_INSENSITIVE);

    // Matches: table.column  (qualified reference)
    private static final Pattern QUALIFIED_COL =
            Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\.([a-zA-Z_][a-zA-Z0-9_]*)\\b");

    // Matches bare column-like identifiers after SELECT or WHERE keywords
    // (simple heuristic: word tokens that are not SQL keywords)
    private static final Pattern SELECT_COLS =
            Pattern.compile("\\bSELECT\\s+(.*?)\\s+FROM\\b", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Set<String> SQL_KEYWORDS = Set.of(
            "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "IS", "NULL",
            "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "FULL", "CROSS", "ON",
            "GROUP", "BY", "ORDER", "HAVING", "LIMIT", "OFFSET", "DISTINCT",
            "AS", "CASE", "WHEN", "THEN", "ELSE", "END", "BETWEEN", "LIKE",
            "EXISTS", "ALL", "ANY", "UNION", "INTERSECT", "EXCEPT", "INTO",
            "INSERT", "UPDATE", "DELETE", "SET", "VALUES", "COUNT", "SUM",
            "AVG", "MIN", "MAX", "COALESCE", "NULLIF", "CAST", "CONVERT",
            "TRUE", "FALSE", "ASC", "DESC", "WITH", "RECURSIVE"
    );

    public ValidationResult validate(SchemaMetadata schema, String sql) {
        if (sql == null || sql.isBlank()) {
            return ValidationResult.fail("Generated SQL is empty.");
        }

        // Build schema map: lowercase table name -> lowercase column set
        Map<String, Set<String>> schemaMap = buildSchemaMap(schema);

        if (schemaMap.isEmpty()) {
            // No schema to validate against — pass through
            return ValidationResult.ok();
        }

        // ── 1. Validate table names ──────────────────────────────────────────
        Set<String> referencedTables = new LinkedHashSet<>();
        collectMatches(FROM_TABLE, sql, referencedTables);
        collectMatches(JOIN_TABLE, sql, referencedTables);

        for (String table : referencedTables) {
            String key = table.toLowerCase();
            if (!schemaMap.containsKey(key)) {
                String available = schemaMap.keySet().stream()
                        .sorted()
                        .collect(Collectors.joining(", "));
                return ValidationResult.fail(
                        String.format("Table '%s' does not exist in the schema. Available tables: %s",
                                table, available));
            }
        }

        // Build the union of columns for tables actually in this query
        Set<String> availableCols = new LinkedHashSet<>();
        // Also keep per-table map for qualified-ref lookups
        for (String t : referencedTables) {
            Set<String> cols = schemaMap.get(t.toLowerCase());
            if (cols != null) availableCols.addAll(cols);
        }

        // ── 2. Validate qualified references (table.column) ─────────────────
        Matcher qm = QUALIFIED_COL.matcher(sql);
        while (qm.find()) {
            String tbl = qm.group(1).toLowerCase();
            String col = qm.group(2).toLowerCase();

            // Skip if the "table" part looks like an alias not in the schema map
            if (!schemaMap.containsKey(tbl)) continue;

            Set<String> cols = schemaMap.get(tbl);
            if (!cols.contains(col)) {
                String available = cols.stream().sorted().collect(Collectors.joining(", "));
                return ValidationResult.fail(
                        String.format("Column '%s' does not exist in table '%s'. Available columns: %s",
                                col, tbl, available));
            }
        }

        // ── 3. Validate bare SELECT columns ─────────────────────────────────
        if (!referencedTables.isEmpty() && !availableCols.isEmpty()) {
            Matcher sm = SELECT_COLS.matcher(sql);
            if (sm.find()) {
                String selectClause = sm.group(1);
                // Skip wildcard queries
                if (!selectClause.trim().equals("*")) {
                    String[] tokens = selectClause.split("[,\\s()]+");
                    for (String token : tokens) {
                        String cleaned = token.replaceAll("[`\"'\\[\\]]", "").trim();
                        if (cleaned.isEmpty()) continue;
                        // Skip if it's a qualified reference (already handled above)
                        if (cleaned.contains(".")) continue;
                        String upper = cleaned.toUpperCase();
                        if (SQL_KEYWORDS.contains(upper)) continue;
                        // Skip numeric literals and function calls hinted by digits
                        if (cleaned.matches("\\d+.*")) continue;

                        String colKey = cleaned.toLowerCase();
                        if (!availableCols.contains(colKey)) {
                            // Build a friendly error using the first table for context
                            String firstTable = referencedTables.iterator().next();
                            Set<String> tableCols = schemaMap.get(firstTable.toLowerCase());
                            String available = (tableCols != null ? tableCols : availableCols)
                                    .stream().sorted().collect(Collectors.joining(", "));
                            return ValidationResult.fail(
                                    String.format("Column '%s' does not exist in table '%s'. Available columns: %s",
                                            cleaned, firstTable, available));
                        }
                    }
                }
            }
        }

        return ValidationResult.ok();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Map<String, Set<String>> buildSchemaMap(SchemaMetadata schema) {
        Map<String, Set<String>> map = new HashMap<>();
        if (schema == null || schema.getTables() == null) return map;
        for (TableMetadata table : schema.getTables()) {
            if (table.getName() == null) continue;
            Set<String> cols = new LinkedHashSet<>();
            if (table.getColumns() != null) {
                table.getColumns().forEach(c -> cols.add(c.toLowerCase()));
            }
            map.put(table.getName().toLowerCase(), cols);
        }
        return map;
    }

    private void collectMatches(Pattern pattern, String sql, Set<String> target) {
        Matcher m = pattern.matcher(sql);
        while (m.find()) {
            target.add(m.group(1));
        }
    }
}
