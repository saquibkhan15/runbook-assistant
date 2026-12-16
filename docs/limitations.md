# Limitations

Honest list of what this project does not do, or does only partly.

## Scope
- Single-user local prototype, with no authentication. The app is accessed through localhost; the default configuration does not enforce a loopback-only bind. Do not expose it to other networks.
- Markdown files from one folder; no upload, PDF or Office parsing.
- No conversation memory: every question is independent.
- No streaming: the answer appears when generation finishes.
- Nothing is deployed to AWS. `docs/aws-design.md` is a proposal.

## Quality
- **Small local model.** `qwen3.5:4b` on a laptop CPU. Instruction-following and refusal failures were observed. Hosted models were not benchmarked, so no comparative quality or speed claim is made.
- **Evidence gate is a heuristic.** A single similarity threshold tuned on 10 development questions. On held-out questions it wrongly refused 2 of 22 answerable questions that were phrased differently from the documents.
- **Citation validity is not support.** The system checks that cited sources exist, not that they support each sentence. Support was reviewed manually for the reported run.
- **Key-fact scoring is string matching.** A correct answer that paraphrases a fact ("five" vs "5") can be marked as missing it where no alternative was listed.
- **Small evaluation.** 33 held-out and 10 development questions, written by the same author as the corpus. Percentages on samples this small are indicative only; counts are reported alongside.
- **Synthetic corpus.** 19 short fictional company documents plus two deliberately malicious fixtures, 21 files total. Results do not establish performance on real organizational runbooks.

## Security
- Prompt-injection mitigations are basic (pattern checks, quarantine, prompt structure) and are evaluated only on the tested cases. A subtle poisoned document (`RB-098`) is not caught by the pattern check.
- No document provenance or approval workflow: anyone who can write to `corpus/` can change what the assistant says.

## Performance
- On the target laptop a warm answer takes about 30-40 seconds (p50, two runs) and up to about 77 seconds; there is no streaming, so the user waits for the full answer.
- Latency figures are from a specific machine and depend heavily on CPU, other running applications and whether the model is already loaded.
- Only one question is processed at a time efficiently; concurrent questions queue inside Ollama.
