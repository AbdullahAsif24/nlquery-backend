# SQLMind 🧠

> **Natural Language → SQL** — a Spring Boot backend that converts plain-English questions into validated SQL queries using Google Gemini AI.

---

## Table of Contents

- [Overview](#overview)
- [Architecture](#architecture)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Getting Started](#getting-started)
  - [Prerequisites](#prerequisites)
  - [Environment Variables](#environment-variables)
  - [Running Locally](#running-locally)
- [API Reference](#api-reference)
  - [Schema Endpoints](#schema-endpoints)
  - [Query Endpoints](#query-endpoints)
- [SQL Validation Pipeline](#sql-validation-pipeline)
- [Sample Schemas](#sample-schemas)
- [Data Model](#data-model)

---

## Overview

SQLMind accepts a SQL DDL schema from the user, stores it in a session, then answers natural-language questions about that schema by generating validated SQL via the Gemini 2.0 Flash model.

Key capabilities:

- **Schema ingestion** — parse any SQL DDL, store it, and retrieve it by session ID.
- **AI-powered SQL generation** — Gemini produces `{ sql, explanation }` JSON for every question.
- **Schema validation** — every generated query is checked against the actual schema before being returned.
- **Auto-retry** — if the AI hallucinates a column or table, the error is injected back into the prompt for a single corrective retry.
- **Query history** — every successful query is persisted and can be replayed per session.

---

## Architecture

```
Client
  │
  ├─ POST /schema          → SchemaController → SchemaParserService → PostgreSQL (SchemaSession)
  │
  └─ POST /query           → QueryController
                                 │
                                 ├─ 1. Fetch SchemaSession from DB
                                 ├─ 2. SQLGenerationService → Gemini 2.0 Flash
                                 ├─ 3. SchemaParserService  → SchemaMetadata
                                 ├─ 4. SchemaValidator      → ValidationResult
                                 │       ├─ PASS → save QueryRecord, return 200 { validated: true }
                                 │       └─ FAIL → retry with error-injected prompt
                                 │                   ├─ PASS → save QueryRecord, return 200
                                 │                   └─ FAIL → return 400 { error: "..." }
                                 └─ GET /query/history/{sessionId} → QueryRecord list
```

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3 |
| AI Client | Spring AI (`spring-ai-google-genai`) |
| AI Model | Google Gemini 2.0 Flash |
| Database | PostgreSQL |
| ORM | Spring Data JPA / Hibernate |
| Build | Maven (Maven Wrapper included) |
| Utilities | Lombok, Jackson |

---

## Project Structure

```
src/main/java/com/project/nlquery/
│
├── controller/
│   ├── QueryController.java       # POST /query, GET /query/history/{id}
│   └── SchemaController.java      # POST /schema, GET /schema/{id}, /samples
│
├── service/
│   ├── PromptBuilder.java         # Builds initial & retry prompts for Gemini
│   ├── SQLGenerationService.java  # Calls Gemini, parses JSON response
│   ├── SchemaParserService.java   # Extracts tables & columns from DDL via regex
│   └── SchemaValidator.java       # Validates generated SQL against parsed schema
│
├── dto/
│   ├── QueryRequest.java          # { sessionId, question }
│   ├── SQLResult.java             # { sql, explanation, sessionId, validated }
│   ├── SchemaMetadata.java        # { tables: [TableMetadata] }
│   ├── TableMetadata.java         # { name, columns: [String] }
│   ├── SchemaRequest.java         # { schema }
│   ├── SchemaResponse.java        # { sessionId }
│   └── ValidationResult.java      # { passed, errorMessage }
│
├── entity/
│   ├── SchemaSession.java         # JPA – stores raw DDL + parsed JSON
│   └── QueryRecord.java           # JPA – stores each NL→SQL interaction
│
├── repository/
│   ├── SchemaSessionRepository.java
│   └── QueryRecordRepository.java
│
└── config/
    └── SecurityConfig.java

src/main/resources/
├── application.yml
└── samples/
    ├── ecommerce.sql
    ├── hr.sql
    └── blog.sql
```

---

## Getting Started

### Prerequisites

| Requirement | Version |
|---|---|
| Java | 21+ |
| PostgreSQL | 14+ |
| Google Gemini API key | — |

### Environment Variables

| Variable | Default | Description |
|---|---|---|
| `GEMINI_API_KEY` | *(required)* | Google AI Studio API key |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5433/sqlmind` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | `postgres` | DB username |
| `SPRING_DATASOURCE_PASSWORD` | `postgres` | DB password |
| `PORT` | `8080` | HTTP server port |

Create a `.env` file or export these in your shell before starting the app.

### Running Locally

```bash
# 1. Clone & navigate
git clone <repo-url>
cd backend/nlquery

# 2. Start PostgreSQL (example with Docker)
docker run -d \
  --name sqlmind-db \
  -e POSTGRES_DB=sqlmind \
  -e POSTGRES_USER=postgres \
  -e POSTGRES_PASSWORD=postgres \
  -p 5433:5432 \
  postgres:16

# 3. Set environment variables
export GEMINI_API_KEY=your_key_here

# 4. Run
./mvnw spring-boot:run
```

The server starts on `http://localhost:8080`.

---

## API Reference

### Schema Endpoints

#### `POST /schema` — Upload a DDL schema

Creates a new schema session and returns its ID.

**Request body:**
```json
{
  "schema": "CREATE TABLE users (id BIGINT PRIMARY KEY, name VARCHAR(255), email VARCHAR(255));"
}
```

**Response `200 OK`:**
```json
{
  "sessionId": "550e8400-e29b-41d4-a716-446655440000"
}
```

---

#### `GET /schema/{sessionId}` — Retrieve a session

**Response `200 OK`:**
```json
{
  "id": "550e8400-...",
  "schemaText": "CREATE TABLE users ...",
  "parsedTables": [
    { "name": "users", "columns": ["id", "name", "email"] }
  ],
  "createdAt": "2026-04-01T08:00:00"
}
```

---

#### `GET /schema/samples` — List available sample schemas

**Response `200 OK`:**
```json
["ecommerce", "hr", "blog"]
```

---

#### `GET /schema/samples/{name}` — Fetch a sample DDL

Returns the raw SQL DDL text for `ecommerce`, `hr`, or `blog`.

---

### Query Endpoints

#### `POST /query` — Generate SQL from a natural-language question

**Request body:**
```json
{
  "sessionId": "550e8400-e29b-41d4-a716-446655440000",
  "question": "Show me all orders placed in the last 30 days"
}
```

**Response `200 OK` (validation passed):**
```json
{
  "sql": "SELECT * FROM orders WHERE created_at >= NOW() - INTERVAL '30 days';",
  "explanation": "Retrieves all orders created within the last 30 days.",
  "sessionId": "550e8400-...",
  "validated": true
}
```

**Response `400 Bad Request` (hallucinated column, retry also failed):**
```json
{
  "error": "Column 'order_date' does not exist in table 'orders'. Available columns: id, user_id, total, status, created_at"
}
```

**Response `404 Not Found`:**
```json
{
  "message": "Session not found: <sessionId>"
}
```

---

#### `GET /query/history/{sessionId}` — Retrieve query history

Returns all past queries for a session, newest first.

**Response `200 OK`:**
```json
[
  {
    "id": "...",
    "sessionId": "...",
    "question": "Show me all orders placed in the last 30 days",
    "generatedSql": "SELECT * FROM orders ...",
    "explanation": "Retrieves all orders ...",
    "createdAt": "2026-04-01T08:05:00"
  }
]
```

---

## SQL Validation Pipeline

`SchemaValidator` performs three layers of checks against the parsed DDL metadata:

| Check | What it validates |
|---|---|
| **Table names** | Every table in `FROM` / `JOIN` clauses exists in the schema |
| **Qualified columns** | Every `table.column` reference uses a valid column for that table |
| **Bare SELECT columns** | Identifiers in the `SELECT` clause exist in at least one referenced table |

If a check fails, the exact error (including the list of valid names) is injected into the retry prompt:

```
IMPORTANT – your previous attempt contained an error:
Column 'order_date' does not exist in table 'orders'. Available columns: id, user_id, total, status, created_at
You MUST use only the table and column names that exist in the schema above.
```

The model gets **one retry**. If it still produces an invalid query, `POST /query` returns `HTTP 400` with the error message.

---

## Sample Schemas

Three built-in DDL samples are bundled under `src/main/resources/samples/`:

| Name | Tables |
|---|---|
| `ecommerce` | orders, products, customers, order_items |
| `hr` | employees, departments, salaries |
| `blog` | posts, comments, users, tags |

Load a sample with `GET /schema/samples/ecommerce`, then POST that DDL to `/schema` to get a session ID.

---

## Data Model

```
SchemaSession
─────────────
id            UUID  (PK)
schemaText    TEXT
parsedTablesJson TEXT
createdAt     TIMESTAMP

QueryRecord
───────────
id            UUID  (PK)
sessionId     UUID  (FK → SchemaSession.id)
question      TEXT
generatedSql  TEXT
explanation   TEXT
createdAt     TIMESTAMP
```
