# ADR 0003: Section-based chunking and all-or-nothing idempotent ingestion

Status: accepted (15 Dec 2026)

## Chunking
One chunk per `##` section, because a runbook section (Symptoms, Diagnosis, Mitigation) is the unit an on-call engineer needs. Sections over 1,200 characters are split on paragraph boundaries. Each chunk is embedded as `Document title > Section heading` followed by the text, so a chunk such as "Mitigation" still carries which runbook it belongs to. The corpus produces 101 chunks from 21 files.

## Idempotency
Each document's hash is `SHA-256(index fingerprint + file content)`. The fingerprint includes the embedding model name, vector dimensions, chunk size, a preprocessing version constant and the injection-rule version (added after an evaluation exposed stale quarantine decisions; see `docs/evaluation.md`, H33). Re-running ingestion with no changes does nothing; changing any part of the fingerprint re-indexes everything.

## Failure behaviour
Parsing and embedding (slow, and the part that fails, for example when Ollama is down) happen before any transaction opens. All replacements and deletions are then applied in a single transaction. If anything fails, the previous index is untouched and the app keeps serving it. An integration test proves this with a deliberately invalid corpus.

## Not done (deliberately)
An asynchronous outbox-driven ingestion pipeline. With a folder of Markdown files and one user there is no requirement that justifies it. The AWS design describes when it would be (many uploads, large files, multiple writers).
