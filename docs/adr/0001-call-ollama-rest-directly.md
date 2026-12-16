# ADR 0001: Call Ollama's REST API directly instead of using Spring AI

Status: accepted (15 Dec 2026)

## Context
Spring AI 2.1 supports Ollama and pgvector and would remove some code. The project's purpose is to be explained and defended in interviews by someone who did not write the code, within a two-day build.

## Decision
Use a small hand-written client (`OllamaClient`, about 100 lines) over `/api/chat` and `/api/embed`, behind two interfaces, `ChatModel` and `EmbeddingModel`. Retrieval SQL is also written by hand.

## Consequences
- Every request to the model and every query is visible in the code, so "what exactly is sent to the model?" has a one-file answer.
- Fewer framework version risks on a brand-new Spring Boot 4 line.
- We give up Spring AI features we do not need here (advisors, chat memory, tool calling, many providers).
- Moving to Amazon Bedrock is an adapter-based migration path, not a drop-in swap: a Bedrock adapter must handle IAM authentication, Bedrock request and response formats, a different embedding model (and therefore new vector dimensions and a full re-index), and operational concerns such as throttling and quotas. See `docs/aws-design.md`.
