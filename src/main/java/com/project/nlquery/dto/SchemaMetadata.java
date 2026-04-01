package com.project.nlquery.dto;
import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SchemaMetadata {
    private List<TableMetadata> tables;
}
