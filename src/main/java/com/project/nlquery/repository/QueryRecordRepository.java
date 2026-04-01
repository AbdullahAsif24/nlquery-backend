package com.project.nlquery.repository;

import com.project.nlquery.entity.QueryRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface QueryRecordRepository extends JpaRepository<QueryRecord, UUID> {
    List<QueryRecord> findBySessionIdOrderByCreatedAtDesc(UUID sessionId);
}
