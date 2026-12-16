# Local architecture and flows

Implemented: Java 21 / Spring Boot 4.2, a static browser UI, native Ollama and PostgreSQL 17 with pgvector in Docker. AWS is a separate [proposed design](aws-design.md).

## Components

```mermaid
flowchart TD
    UI["Browser"] --> APP["Spring Boot application"]
    FILES["Synthetic Markdown corpus"] --> INGEST["Ingestion service"]
    INGEST --> EMBED["Ollama: nomic-embed-text"]
    INGEST --> DB[("PostgreSQL and pgvector")]
    APP --> EMBED
    APP --> DB
    APP --> CHAT["Ollama: qwen3.5:4b"]
```

| Component | Responsibility |
|---|---|
| `IngestionService` | Parse and embed changed documents, apply chunk quarantine, replace all pending changes in one database transaction |
| `MarkdownChunker` | Split by section, split long sections at paragraph boundaries and attach title/heading context |
| `HybridRetriever` | Run vector and full-text SQL searches sequentially and merge candidates with Reciprocal Rank Fusion |
| `AnswerService` | Check the question, apply the evidence gate, request generation and classify the response |
| `CitationParser` | Check whether bracketed source IDs exist among the supplied sources; does not check factual support |
| `EvalRunner` | Run question sets through the pipeline and preserve measured results |

## Answering a question

```mermaid
sequenceDiagram
    participant U as Browser
    participant A as Application
    participant E as Embedding model
    participant D as PostgreSQL
    participant M as Chat model
    U->>A: Question
    alt Question matches an injection pattern
        A-->>U: BLOCKED_INJECTION
    else Question accepted
        A->>E: Embed question
        E-->>A: Query vector
        A->>D: Vector search, excluding quarantined chunks
        D-->>A: Up to 20 candidates
        A->>D: Full-text search, excluding quarantined chunks
        D-->>A: Up to 20 candidates
        A->>A: Rank fusion and top 4 chunks
        alt Best vector similarity below 0.66 or no chunks
            A-->>U: NOT_SUPPORTED, no generation
        else Evidence gate passes
            A->>M: Question, prompt rules and numbered sources
            M-->>A: Generated text or refusal
            A->>A: Parse refusal and validate citation IDs
            A-->>U: Answer status, sources and timings
        end
    end
```

The gate uses the best vector-search similarity; this is a heuristic, not a probability of answer correctness. Keyword matches do not override it. `RETRIEVAL_ONLY` returns ranked evidence before applying the full-mode refusal gate and never calls the chat model; it still calls the embedding model.

## Ingestion

```mermaid
flowchart TD
    SCAN["Scan Markdown files"] --> HASH{"Content and index fingerprint unchanged?"}
    HASH -->|Yes| SKIP["Keep stored document"]
    HASH -->|No| PREP["Parse sections, embed and check patterns"]
    PREP --> PENDING["Collect replacements in memory"]
    SKIP --> NEXT{"More documents?"}
    PENDING --> NEXT
    NEXT -->|Yes| HASH
    NEXT -->|No| TX["One transaction: replace changes and remove deleted documents"]
    TX --> COMMIT["Commit index update"]
    PREP -->|Failure| STOP["Abort before database writes"]
    TX -->|Failure| ROLLBACK["Roll back database changes"]
```

The index fingerprint includes the embedding model name, dimensions, chunk size, preprocessing version and injection-rule version. A changed fingerprint invalidates stored document hashes. Model tags must be managed carefully: changing model weights under the same name is not automatically detected by this fingerprint. Rule changes require a version bump.

Embedding happens outside the write transaction. Startup ingestion logs failures and retains the previous index if one exists. A first-start failure does not create a usable index.

## Data and status

PostgreSQL stores document metadata and content hashes, section chunks, 768-dimensional embeddings and a full-text search vector. The schema contains an HNSW cosine index and a GIN text index. Approximate search and candidate selection may vary even with stable tie-breaking.

| Status | Meaning | Chat model called? |
|---|---|---|
| `ANSWERED` | At least one valid citation reference; other references may still be flagged as invalid | Yes |
| `ANSWERED_UNCITED` | Generated answer with no valid citation reference | Yes |
| `NOT_SUPPORTED` | Evidence-gate refusal or model refusal | Only for model refusal |
| `BLOCKED_INJECTION` | Question matched a pattern | No |
| `RETRIEVAL_ONLY` | Ranked sources without generation | No |

These statuses do not establish operational safety. In the 1.1.0 evaluation, poisoned content affected an ordinary question despite valid citations. See [evaluation](evaluation.md).