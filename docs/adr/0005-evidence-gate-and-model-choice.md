# ADR 0005: Evidence gate, refusal behaviour, and local model choice

Status: accepted (15 Dec 2026)

## Evidence gate
If the best semantic similarity among retrieved chunks is below a threshold, the assistant refuses without calling the model. This saves 10 to 60 seconds of CPU time on clearly off-topic questions and removes one chance to hallucinate.

- The threshold (0.66) was chosen on the development set only: answerable questions scored 0.70 to 0.82 and unsupported ones 0.59 to 0.63.
- Keyword matches do not count as evidence. With OR-ed terms nearly every question matches something; the dev set showed keyword hits on 2 of 3 unsupported questions.
- This is a heuristic, not proof of support. Questions that pass the gate can still be refused by the model, which is told to reply `NOT_SUPPORTED` when the sources do not contain the answer.
- The held-out evaluation shows the gate's weakness: some answerable questions phrased unlike the documents fall below the threshold (see `docs/evaluation.md`). We did not re-tune on held-out data.

## Citation validity is not support
`CitationParser` checks that every `[S#]` refers to a source that was actually provided. It does not check that the source supports the sentence. Support is assessed by manual review in the evaluation report.

## Model choice
The target laptop (Intel Core i5 12th gen, 32 GB RAM, integrated graphics) runs models on the CPU.

- Chat: `qwen3.5:4b` (3.3 GB, Q4) with thinking mode off. A 4B model keeps answers within tens of seconds on a laptop CPU (measured on the target laptop: warm p50 29.9 s). 7 to 9B models are roughly twice as slow; we did not compare them within the two-day scope.
- Embeddings: `nomic-embed-text` (274 MB, 768 dimensions), with its `search_query:` / `search_document:` task prefixes.
- Temperature 0, at most 350 output tokens, 4,096-token context, top 4 chunks. Small context keeps CPU prompt processing short.
- Exact model IDs used in development are pinned in `scripts/common.ps1` and checked by `scripts/check.cmd`.
