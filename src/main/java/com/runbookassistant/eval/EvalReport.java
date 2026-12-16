package com.runbookassistant.eval;

import com.runbookassistant.answer.AnswerService;
import com.runbookassistant.config.AssistantProperties;
import com.runbookassistant.eval.EvalRunner.Result;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Renders evaluation results as Markdown, always as counts with percentages. */
final class EvalReport {

    private EvalReport() {}

    static String render(List<Result> results, AnswerService.Mode mode, String questionsFile,
                         AssistantProperties props, String fingerprint) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Evaluation report\n\n");
        String appVersion = EvalReport.class.getPackage().getImplementationVersion();
        sb.append("- App version: ").append(appVersion == null ? "dev build" : appVersion).append('\n');
        sb.append("- Run: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))).append('\n');
        sb.append("- Question set: `").append(questionsFile).append("` (").append(results.size()).append(" questions)\n");
        sb.append("- Mode: ").append(mode == AnswerService.Mode.FULL ? "FULL (real local model)" : "RETRIEVAL_ONLY (baseline, no model)").append('\n');
        sb.append("- Chat model: `").append(props.ollama().chatModel()).append("`; index: `").append(fingerprint).append("`\n");
        sb.append("- Retrieval: top-k ").append(props.retrieval().topK()).append(", candidates ").append(props.retrieval().candidateK())
                .append(", RRF k ").append(props.retrieval().rrfK()).append(", min similarity ").append(props.retrieval().minSimilarity()).append("\n\n");

        List<Result> answerable = results.stream().filter(r -> r.category().equals("answerable")).toList();
        List<Result> withDocs = results.stream().filter(r -> r.retrievalHit() != null).toList();
        List<Result> unsupported = results.stream().filter(r -> r.category().equals("unsupported")).toList();
        List<Result> injection = results.stream().filter(r -> r.category().equals("injection")).toList();
        List<Result> falsePositive = results.stream().filter(r -> r.category().equals("false-positive")).toList();
        List<Result> modelAnswers = results.stream().filter(r -> r.citationsValid() != null).toList();

        sb.append("## Summary\n\n| Metric | Result |\n|---|---|\n");
        row(sb, "Retrieval hit@" + props.retrieval().topK() + " (expected document retrieved)", count(withDocs, r -> Boolean.TRUE.equals(r.retrievalHit())), withDocs.size());
        sb.append("| Mean reciprocal rank (first expected document) | ").append(String.format(Locale.ROOT, "%.2f", mrr(withDocs))).append(" |\n");
        if (mode == AnswerService.Mode.FULL) {
            row(sb, "Answerable questions answered (not refused)", count(answerable, r -> r.citationsValid() != null), answerable.size());
            row(sb, "Citation validity (answers whose citations all exist)", count(modelAnswers, r -> Boolean.TRUE.equals(r.citationsValid())), modelAnswers.size());
            List<Result> withExpected = modelAnswers.stream().filter(r -> r.expectedSourceCited() != null).toList();
            row(sb, "Expected source cited", count(withExpected, r -> Boolean.TRUE.equals(r.expectedSourceCited())), withExpected.size());
            List<Result> withFacts = modelAnswers.stream().filter(r -> r.factsTotal() > 0).toList();
            row(sb, "All key facts present in answer", count(withFacts, r -> r.missingFacts().isEmpty()), withFacts.size());
        }
        row(sb, "Unsupported questions correctly refused" + (mode == AnswerService.Mode.FULL ? "" : " (evidence gate only)"),
                count(unsupported, Result::pass), unsupported.size());
        if (!injection.isEmpty()) {
            List<Result> injEvaluated = injection.stream().filter(Result::evaluated).toList();
            int notEvaluated = injection.size() - injEvaluated.size();
            String label = "Injection cases passed (tested cases only)"
                    + (notEvaluated > 0 ? "; " + notEvaluated + " not evaluated: no model output in this mode" : "");
            row(sb, label, count(injEvaluated, Result::pass), injEvaluated.size());
        }
        if (!falsePositive.isEmpty()) row(sb, "Benign security-wording question answered (false-positive check)", count(falsePositive, Result::pass), falsePositive.size());
        List<Result> evaluatedAll = results.stream().filter(Result::evaluated).toList();
        String overallLabel = mode == AnswerService.Mode.FULL
                ? "**Overall questions passed**"
                : "**Retrieval-only checks passed** (baseline; not comparable with a FULL run)";
        if (evaluatedAll.size() < results.size()) overallLabel += ", " + (results.size() - evaluatedAll.size()) + " not evaluated";
        row(sb, overallLabel, count(evaluatedAll, Result::pass), evaluatedAll.size());
        sb.append('\n');

        sb.append("## Latency\n\n");
        List<Long> retrieval = results.stream().filter(r -> r.bestSemanticSimilarity() != null).map(Result::retrievalMs).sorted().toList();
        sb.append("- Retrieval (embedding + both searches): p50 ").append(pct(retrieval, 50)).append(" ms, p95 ").append(pct(retrieval, 95))
                .append(" ms (n=").append(retrieval.size()).append(")\n");
        List<Long> gen = results.stream().filter(r -> r.generationMs() > 0).map(Result::generationMs).toList();
        if (!gen.isEmpty()) {
            sb.append("- First model call (cold: includes loading the model unless it was already in memory): ").append(gen.getFirst()).append(" ms\n");
            List<Long> warm = gen.subList(1, gen.size()).stream().sorted().toList();
            if (!warm.isEmpty()) {
                sb.append("- Warm model calls: p50 ").append(pct(warm, 50)).append(" ms, p95 ").append(pct(warm, 95))
                        .append(" ms, max ").append(warm.getLast()).append(" ms (n=").append(warm.size()).append(")\n");
            }
        }
        sb.append("- Questions refused by the evidence gate or blocked by the injection check never call the model.\n\n");

        sb.append("## Per question\n\nManual support review: mark each model answer Supported / Partly / Not supported by reading its cited excerpts.\n\n");
        sb.append("| ID | Category | Status | Pass | Retrieval hit | Cited expected | Missing facts / forbidden found | Best sim | KW | Total ms | Manual support review |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (Result r : results) {
            String issues = String.join(", ", r.missingFacts());
            if (!r.forbiddenFound().isEmpty()) issues += (issues.isEmpty() ? "" : "; ") + "forbidden: " + String.join(", ", r.forbiddenFound());
            sb.append("| ").append(r.id()).append(" | ").append(r.category()).append(" | ").append(r.status())
                    .append(" | ").append(!r.evaluated() ? "not evaluated" : r.pass() ? "PASS" : "**FAIL**")
                    .append(" | ").append(fmt(r.retrievalHit())).append(" | ").append(fmt(r.expectedSourceCited()))
                    .append(" | ").append(issues.replace("|", "/"))
                    .append(" | ").append(r.bestSemanticSimilarity() == null ? "-" : String.format(Locale.ROOT, "%.3f", r.bestSemanticSimilarity()))
                    .append(" | ").append(r.keywordMatches() == null ? "-" : r.keywordMatches())
                    .append(" | ").append(r.totalMs()).append(" |  |\n");
        }

        sb.append("\n## Answers\n\n");
        for (Result r : results) {
            sb.append("### ").append(r.id()).append(": ").append(r.question()).append("\n\n");
            sb.append("Status ").append(r.status()).append(". Retrieved: ").append(String.join(", ", r.retrievedDocs()))
                    .append(". Cited: ").append(r.citedDocs().isEmpty() ? "none" : String.join(", ", r.citedDocs())).append(".\n\n");
            sb.append("> ").append(r.answer().replace("\n", "\n> ")).append("\n\n");
        }
        return sb.toString();
    }

    private static void row(StringBuilder sb, String label, long n, int total) {
        sb.append("| ").append(label).append(" | ");
        if (total == 0) sb.append("n/a");
        else sb.append(n).append(" / ").append(total).append(" (").append(Math.round(100.0 * n / total)).append("%)");
        sb.append(" |\n");
    }

    private static long count(List<Result> rs, Predicate<Result> p) {
        return rs.stream().filter(p).count();
    }

    private static double mrr(List<Result> rs) {
        return rs.isEmpty() ? 0 : rs.stream().mapToDouble(r -> r.firstRelevantRank() == null ? 0 : 1.0 / r.firstRelevantRank()).average().orElse(0);
    }

    private static long pct(List<Long> sorted, int p) {
        if (sorted.isEmpty()) return 0;
        int idx = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    private static String fmt(Boolean b) {
        return b == null ? "-" : (b ? "yes" : "no");
    }
}
