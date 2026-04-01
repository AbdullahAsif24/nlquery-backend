package com.project.nlquery.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SQLResult {
    private String sql;
    private String explanation;
    private UUID sessionId;
    private boolean validated;
}
