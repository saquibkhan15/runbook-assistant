# ADR 0002: PostgreSQL + pgvector with hybrid search and Reciprocal Rank Fusion

Status: accepted (15 Dec 2026)

## Context
Runbooks mix natural language ("queue is growing") with exact identifiers (`payments-inbound-dlq`, `LedgerSnapshotNotReady`, `RB-006`). Pure semantic search is weak on exact identifiers; pure keyword search is weak on paraphrases.

## Decision
- Store chunks, vectors (pgvector, HNSW, cosine) and a generated `tsvector` column in one PostgreSQL table.
- Run both searches (top 20 each) and merge with Reciprocal Rank Fusion: `score = sum(1 / (60 + rank))`.
- Keyword terms are OR-ed and ranked with `ts_rank_cd`, because PostgreSQL's default AND semantics return nothing for most natural questions.

## Deterministic ordering (added in 1.1.0)
Equal scores are common (for example rank 1 in one list and rank 1 in the other give the same fused score). Ties are broken by document ID and section position, in SQL and in the fusion step, not by database row ID. Row IDs change when a document is re-indexed, and in 1.0.0 that changed which sections reached the model (seen on H09). The HNSW index is approximate; with about 100 chunks and the default search width it behaved consistently in testing, but that was not separately verified.

## Why RRF
RRF uses ranks, not raw scores. Cosine similarity and `ts_rank_cd` live on different scales, and RRF avoids calibrating them against each other. k = 60 is the commonly used default; it was not tuned.

## Alternatives considered
- A dedicated vector database (OpenSearch, Qdrant): another moving part, and no transactional link between a document and its chunks.
- In-memory vector store: no persistence and no realistic path to Aurora.

## Consequences
- One store, atomic re-indexing, simple to run in Docker, maps to Aurora PostgreSQL with pgvector in AWS.
- Vector dimension (768) is fixed in the schema; changing the embedding model needs a schema change and re-index.
