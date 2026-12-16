# Proposed AWS architecture (NOT deployed)

> **Status: design only.** Nothing on this page has been built, deployed or measured. It describes how the implemented local system would map to AWS, what would have to change, and the main security, observability and cost considerations. Service limits and prices must be checked against current AWS documentation before any real deployment.

## Mapping from local to AWS

| Local (implemented) | AWS (proposed) | What changes |
|---|---|---|
| Spring Boot app on laptop | Proposed: the same app as a container on ECS Fargate behind an internal ALB | To be built: a container image (none exists yet), an ECS task definition and IAM task role. The existing `/actuator/health` endpoint could serve as the health check |
| Ollama `qwen3.5:4b` | Amazon Bedrock text model via `InvokeModel`/`Converse` | New `BedrockChatModel` adapter: IAM auth (SigV4 via SDK), request/response format, throttling retries, model access enablement |
| Ollama `nomic-embed-text` (768-d) | Bedrock embedding model (e.g. Titan Text Embeddings) | New adapter, **different dimensions** (schema change), **full re-index**, new index fingerprint |
| PostgreSQL + pgvector in Docker | Aurora PostgreSQL with pgvector | Same SQL; connection via RDS Proxy; credentials from Secrets Manager |
| `corpus/` folder | S3 bucket (versioned) | Ingestion reads S3 objects instead of files |
| Startup / button re-index | S3 event -> SQS -> ingestion worker | Only justified at scale; see below |
| Regex injection check | Same, plus Bedrock Guardrails (prompt attack filter) | Additional layer; still not a guarantee |

The `ChatModel` / `EmbeddingModel` interfaces make this an **adapter-based migration path**: retrieval, gating, prompting, citation validation and evaluation code stay the same, but the adapters, schema, index and operations all change.

## Evidence from the local build
These are local measurements from app versions 1.0.0 and 1.1.0 on the laptop CPU. None of them is an AWS measurement, and **AWS latency and cost have not been measured**.
- Laptop: retrieval p50 162 ms; local 4B model generation p50 29.9 s and 39.9 s in two runs. These numbers do not predict AWS latency, which would depend on the Bedrock model, Region, quotas, network path and Aurora configuration. It would have to be measured.
- The evidence gate refused 8 of 33 held-out questions without calling the model (6 correctly, 2 wrongly), and the injection check blocked 1 more. In the AWS design, evidence-gate refusals would need an embedding call but no generation call; pattern-blocked questions would need neither.
- The poisoned runbook RB-098 got through the pattern checks in the local evaluation (H30, H31). That is why the security section adds document provenance and review on top of the existing checks, with Guardrails as a further layer.

## Target architecture

```mermaid
flowchart TD
    USER["Engineer on corporate network"] --> ALB["Internal ALB with OIDC"]
    ALB --> APP["Proposed ECS Fargate application"]
    APP --> BEDROCK["Amazon Bedrock"]
    APP --> PROXY["RDS Proxy"]
    PROXY --> DB[("Aurora PostgreSQL with pgvector")]
    S3[("Versioned S3 runbooks") ] --> QUEUE["Optional SQS ingestion queue and DLQ"]
    QUEUE --> WORKER["Proposed ingestion worker"]
    WORKER --> BEDROCK
    WORKER --> DB
    APP --> LOG["CloudWatch"]
    WORKER --> LOG
```

## When asynchronous ingestion (SQS) is justified
The local version re-indexes a small folder synchronously. A queue becomes worth its complexity when: documents arrive continuously from many authors, files are large enough that embedding takes minutes, or several writers could re-index concurrently. Then: S3 event -> SQS (with DLQ and maxReceiveCount) -> idempotent worker keyed by object version, reusing the existing content-hash idempotency. Without those requirements, a scheduled or on-demand job is simpler.

## Security
- Private subnets. Use VPC endpoints where they exist for the services and Region chosen (Bedrock runtime, S3, Secrets Manager, CloudWatch Logs, ECR). Confirm endpoint availability for the selected Bedrock model and Region before relying on it. Any remaining outbound traffic (for example images not mirrored to ECR, or third-party endpoints) needs a controlled egress path such as a NAT gateway, with outbound access controlled by workload security groups and any required egress filtering. Whether internet egress can be removed entirely has to be verified, not assumed.
- Access through company SSO (ALB OIDC authentication); per-team authorisation if runbooks have different audiences.
- Least-privilege task roles: `bedrock:InvokeModel` on the two model ARNs only; read-only S3 for the app; write to Aurora only for the ingestion worker.
- Secrets Manager for database credentials with rotation; KMS encryption for S3, Aurora and logs.
- Document provenance: only an approved pipeline (for example, merged and reviewed pull requests to a runbooks repo) writes to the bucket. This would make poisoned documents like `RB-098` harder to introduce. It is a proposed control and not a complete one: an approved author can still publish wrong or harmful content, so retrieval-time checks, output checks for destructive commands, and evaluation still apply.
- Bedrock Guardrails as an extra prompt-attack and sensitive-information layer; keep the existing quarantine and output checks.
- Do not log full prompts containing sensitive incident data unless log access is restricted.

## Observability
- Structured logs per question: status, retrieval and generation latency, best similarity, cited document IDs, model ID.
- Metrics and alarms: p95 answer latency, error rate, refusal rate, uncited-answer rate, Bedrock throttling count, ingestion failures and DLQ depth.
- Scheduled evaluation run (the existing `EvalRunner`) against the held-out set after every model, prompt or index change, with results stored for comparison.

## Cost considerations (no figures claimed)
- Main variable cost: Bedrock tokens. Controlled by small top-k, short chunks, an output token limit, and the evidence gate (refused questions cost no generation tokens).
- Fixed costs: Aurora (consider Aurora Serverless v2 with a low minimum capacity), Fargate tasks, VPC interface endpoints (each has an hourly cost), and a NAT gateway if any egress remains.
- Re-indexing cost scales with corpus size times embedding price; content hashing avoids re-embedding unchanged documents.
- Use AWS Budgets alarms and tag every resource; tear down non-production stacks automatically.

## Not covered
Multi-region, multi-tenant isolation, conversation memory, and fine-tuning are out of scope.
