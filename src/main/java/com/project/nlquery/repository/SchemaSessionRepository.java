package com.project.nlquery.repository;

import com.project.nlquery.entity.SchemaSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SchemaSessionRepository extends JpaRepository<SchemaSession, UUID> {
}
