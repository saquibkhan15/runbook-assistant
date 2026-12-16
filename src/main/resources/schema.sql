-- Schema is created on startup (spring.sql.init.mode=always) and is safe to re-run.
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS documents (
    id                 BIGSERIAL PRIMARY KEY,
    doc_id             TEXT        NOT NULL UNIQUE,   -- e.g. RB-001
    source_path        TEXT        NOT NULL,
    title              TEXT        NOT NULL,
    doc_type           TEXT        NOT NULL,
    content_hash       CHAR(64)    NOT NULL,          -- SHA-256 of file content + embedding model
    embedding_model    TEXT        NOT NULL,
    chunk_count        INT         NOT NULL,
    quarantined_chunks INT         NOT NULL,
    ingested_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The vector dimension must match the embedding model (nomic-embed-text = 768).
CREATE TABLE IF NOT EXISTS chunks (
    id                BIGSERIAL PRIMARY KEY,
    document_id       BIGINT  NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    ordinal           INT     NOT NULL,
    heading           TEXT    NOT NULL,
    content           TEXT    NOT NULL,
    indexed_text      TEXT    NOT NULL,
    quarantined       BOOLEAN NOT NULL DEFAULT FALSE,
    quarantine_reason TEXT,
    embedding         vector(768) NOT NULL,
    tsv               tsvector GENERATED ALWAYS AS (to_tsvector('english', indexed_text)) STORED,
    UNIQUE (document_id, ordinal)
);

CREATE INDEX IF NOT EXISTS chunks_embedding_hnsw ON chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX IF NOT EXISTS chunks_tsv_gin ON chunks USING gin (tsv);
