package com.project.nlquery.dto;

import lombok.Data;
import java.util.UUID;

@Data
public class QueryRequest {
    private UUID sessionId;
    private String question;
}
