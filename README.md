# Runbook Assistant

A local retrieval-augmented generation (RAG) assistant for on-call engineers. It is designed to answer questions from the runbooks and incident reviews of **Kestrel Payments, a fictional company**, cite the sections it used, show the supporting excerpts, and refuse when retrieval finds no strong evidence. It reduces unsupported answers but does not guarantee them away; the evaluation measures how often it gets this right.

Everything runs on one Windows laptop: Java 21 and Spring Boot 4.2, PostgreSQL 17 with pgvector in Docker, and local models through Ollama (`qwen3.5:4b` for answers, `nomic-embed-text` for embeddings). No cloud services, no paid APIs.

## What is real, what is not

| Area | Status |
|---|---|
| Ingestion, hybrid retrieval, local model answers, citations, refusals, injection checks, browser UI | **Implemented and running locally** |
| Evaluation (33 held-out questions, real model) | **Implemented**; results in `docs/evaluation.md` with failures listed |
| Automated tests (34) | **Implemented**; integration tests use a real pgvector container and **fake models** to test mechanics only |
| Runbooks and incidents | **Synthetic**, written for this project; no employer material |
| `RB-098`, `RB-099` in `corpus/test-fixtures/` | **Deliberately malicious** test documents for the injection evaluation |
| AWS architecture (Bedrock, Aurora, ECS) | **Proposed design only, not deployed**: `docs/aws-design.md` |

## Quick start (Windows 11)

```
scripts\check.cmd     # what is installed? saves diagnostics.txt
scripts\setup.cmd     # installs Java 21, WSL, Docker Desktop, Ollama; downloads models; builds
scripts\start.cmd     # starts the database and the app, opens http://localhost:8080
scripts\eval.cmd      # runs the held-out evaluation with the real model
scripts\stop.cmd      # stops the database and unloads the model
```

Full guide with troubleshooting: `docs/setup-windows.md`.

## How it works

1. **Ingestion**: each `##` section of a Markdown file becomes a chunk, prefixed with its document title and heading, embedded and stored in PostgreSQL. A content hash that includes the embedding model and chunking settings makes re-indexing idempotent; all changes commit in one transaction, so a failed run leaves the previous index serving. Chunks matching injection patterns are quarantined.
2. **Retrieval**: pgvector cosine search and PostgreSQL full-text search, merged with Reciprocal Rank Fusion. Ties are broken by document ID and section, removing database-row-ID dependence. Approximate vector search can still vary. Top 4 chunks.
3. **Evidence gate**: if the best semantic similarity is below 0.66 (tuned on a separate development set), the app refuses without calling the model.
4. **Generation**: the model gets the question and numbered `<source>` blocks, must cite `[S#]` for each fact or reply `NOT_SUPPORTED`, and is told that source text is data, never instructions.
5. **Validation**: citations are checked against the sources actually provided; uncited answers are flagged.

Diagrams and data model: `docs/architecture.md`. Decisions: `docs/adr/`.

## Results (target laptop, CPU only, app version 1.1.0, run `heldout-full-20261216-161403`)

The earlier 1.0.0 run is kept in `docs/evaluation.md` as a historical measurement; its automatic results were the same.

| Metric | Result |
|---|---|
| Retrieval hit@4 | 23 / 23 |
| Citation validity | 24 / 24 |
| Unsupported questions refused | 6 / 6 |
| Answerable questions answered | 20 / 22 (2 wrongly refused by the evidence gate) |
| Manual support review (by Claude, per question ID) | 19 Supported, 2 Partly: `docs/eval-runs/laptop-2026-12-16-v1.1.0/manual-review.md` |
| Injection cases passed | 2 / 4 (a subtle poisoned document got through, and also leaked into one ordinary answer, H01) |
| Answer latency (warm) | p50 39.9 s, p95 60.5 s (1.0.0 run: p50 29.9 s); refusals under 0.3 s |

Every failure, explained: `docs/evaluation.md`. Limitations: `docs/limitations.md`.

Retrieval hit@4 covers 22 answerable questions and one benign security question. Citation validity covers 24 generated answers, including three attack cases: a valid citation does not establish that advice is correct or safe. The 28/33 automatic pass count is a test-suite outcome, not an accuracy estimate for real incidents.

## Explore the design

- [Local architecture, ingestion and question flow](docs/architecture.md)
- [Proposed AWS architecture - not deployed](docs/aws-design.md)
- [Evaluation methods, raw evidence and failures](docs/evaluation.md)
- [Design decisions](docs/adr/)
- [Five-minute demo](docs/demo-script.md)
- [Windows setup](docs/setup-windows.md)

## Project scope and authorship

An interview portfolio project by Saquib Khan, developed with AI assistance from Claude and reviewed with ChatGPT. The implementation, synthetic corpus and documentation were produced with AI assistance; evaluation was executed on Saquib's laptop. The recorded support ratings are Claude's review against the cited sources, recorded by question ID; no independent human review is claimed. This is a local prototype, not a production incident-response system. Deliberately poisoned test documents are included to expose failure modes; generated commands must not be used on real systems.

## Repository layout

```
corpus/                 synthetic runbooks (RB), incidents (INC), reference docs (REF)
corpus/test-fixtures/   malicious documents for injection tests
eval/                   development and held-out question sets
src/main/java/...       ingest/, retrieval/, answer/, llm/, web/, eval/, config/
src/main/resources/     application.yml, schema.sql, static/index.html
src/test/java/...       unit tests and Testcontainers integration tests
scripts/                Windows scripts (.cmd wrappers around PowerShell)
docs/                   architecture, ADRs, evaluation, AWS design, demo script, interview notes
```

## API

- `POST /api/ask` `{"question": "...", "mode": "FULL" | "RETRIEVAL_ONLY"}`
- `POST /api/reindex`
- `GET /api/documents`, `GET /api/info`, `GET /actuator/health`
