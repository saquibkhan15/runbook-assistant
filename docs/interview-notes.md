# Interview notes: likely questions and short answers

All answers refer to what is implemented in this repository. Keep claims to what the evaluation measured.

**Why RAG instead of fine-tuning?**
Runbooks change frequently; RAG updates the retrieved evidence by re-indexing a file, provides source references an engineer can check, and needs no model training. Fine-tuning alone does not provide retrieval of current documents or verified source attribution. It could complement retrieval for other goals, such as answer style.

**How do you chunk, and why?**
One chunk per `##` section, because a runbook section (Symptoms, Diagnosis, Mitigation) is the unit an on-call engineer needs. Each chunk carries its document title and heading. Long sections split on paragraph boundaries at 1,200 characters. 21 files produce 101 chunks.

**Why hybrid search?**
Runbooks mix prose with exact identifiers (`payments-inbound-dlq`, `LedgerSnapshotNotReady`). Vector search handles paraphrase; full-text handles exact tokens. Reciprocal Rank Fusion merges by rank, so the two score scales never need calibrating.

**Why pgvector rather than a vector database?**
One store for documents, chunks, vectors and the keyword index, so re-indexing is one transaction. It maps directly to Aurora PostgreSQL in AWS. At much larger scale or with heavy filtering needs I would revisit.

**How do you reduce hallucination?**
It reduces the risk but doesn't eliminate it. Four layers: retrieval gate (refuse below a similarity threshold, no model call), a prompt that requires `[S#]` citations or `NOT_SUPPORTED`, citation validation against the sources actually provided, and an `ANSWERED_UNCITED` warning status. Citation validity is not proof of support, so support is reviewed manually in the evaluation.

**How did you choose the threshold?**
On a separate development set: answerable questions scored 0.70-0.82, unsupported 0.59-0.63, so 0.66. On the held-out set it also refused 2 of 22 answerable questions whose wording differed from the documents. I did not re-tune on held-out data; the next step would be a larger dev set or letting the model decide in the borderline band.

**What about prompt injection?**
Pattern checks on questions and on chunks at ingestion (quarantine), plus a prompt that treats sources as data. Tested on 4 attack cases and 1 benign security document. The subtle poisoned document (`RB-098`) gets through: pattern matching cannot stop data poisoning. Provenance and review of who can publish runbooks would be a stronger control, though not a complete one.

**How is ingestion made reliable?**
Content hash includes an index fingerprint (embedding model, dimensions, chunk size, preprocessing version, injection-rule version), so unchanged files are skipped and a model change forces a full re-index. Embedding happens before the transaction; all writes commit in one transaction, so a failure leaves the previous index serving. Both behaviours have integration tests.

**How did you test it?**
34 automated tests (including regression tests for the fingerprint bug and for stable tie-breaking): unit tests, plus integration tests against a real pgvector container (Testcontainers) with deterministic fake models, which test the mechanics. Quality is measured separately with the real model on held-out questions. The two are never mixed.

**How would you run this on AWS?**
See `docs/aws-design.md`: ECS Fargate, Bedrock, Aurora pgvector, S3 with versioning, VPC endpoints, IAM least privilege, Guardrails as an extra layer, CloudWatch metrics including refusal and uncited-answer rates, and the evaluation run on every model or prompt change. SQS ingestion only if uploads become continuous or large.

**Tell me about a bug you found.**
Comparing two evaluation runs, a benign security question was refused on one machine and answered on the other. The cause: changing the injection rules did not change the index fingerprint, so a chunk quarantined by an older, over-broad rule stayed quarantined. Fix: the rule version is part of the fingerprint, so a rule change re-indexes everything.

**What would you do next?**
Streaming answers, a larger and independently written evaluation set, a reranker, a borderline band for the gate, output checks for destructive commands, and document provenance.
