package com.project.nlquery.service;

import com.project.nlquery.dto.SchemaMetadata;
import com.project.nlquery.dto.TableMetadata;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SchemaParserService {

    // Regex to match CREATE TABLE statements and capture the table name and the body inside parentheses
    private static final Pattern CREATE_TABLE_PATTERN = Pattern.compile("CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?([a-zA-Z0-9_]+)\\s*\\((.*?)\\);", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    public SchemaMetadata parseSchema(String schemaText) {
        List<TableMetadata> tables = new ArrayList<>();
        if (schemaText == null || schemaText.trim().isEmpty()) {
            return new SchemaMetadata(tables);
        }

        Matcher tableMatcher = CREATE_TABLE_PATTERN.matcher(schemaText);
        
        while (tableMatcher.find()) {
            String tableName = tableMatcher.group(1);
            String tableBody = tableMatcher.group(2);
            
            List<String> columns = new ArrayList<>();
            // Split by commas that are outside parentheses
            String[] parts = tableBody.split(",(?![^()]*\\))");
            
            for (String part : parts) {
                String cleanPart = part.trim();
                String upperPart = cleanPart.toUpperCase();
                
                // Skip constraints
                if (upperPart.startsWith("PRIMARY KEY") || 
                    upperPart.startsWith("FOREIGN KEY") || 
                    upperPart.startsWith("UNIQUE") || 
                    upperPart.startsWith("CONSTRAINT")) {
                    continue;
                }
                
                // Extract column name (first word)
                String[] words = cleanPart.split("\\s+");
                if (words.length > 0) {
                    String colName = words[0];
                    if (!colName.isEmpty()) {
                        columns.add(colName);
                    }
                }
            }
            
            tables.add(new TableMetadata(tableName, columns));
        }

        return new SchemaMetadata(tables);
    }
}
