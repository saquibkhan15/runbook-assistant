package com.runbookassistant.eval;

import com.runbookassistant.answer.AnswerService;
import com.runbookassistant.answer.AskResponse;
import com.runbookassistant.answer.AskResponse.Status;
import com.runbookassistant.config.AssistantProperties;
import com.runbookassistant.ingest.IngestionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Runs a question set through the real pipeline and writes a Markdown report plus raw JSON.
 * Enabled with --assistant.eval.enabled=true (see scripts/eval.ps1). The app exits when done.
 *
 * Scoring is deliberately simple and transparent:
 *  - retrieval hit: an expected document is among the retrieved top-k sources
 *  - citation validity: every [S#] the model wrote refers to a source it was given
 *  - expected source cited: the model cited at least one expected document
 *  - key facts: each expected fact (alternatives separated by |) appears in the answer text
 *  - refusal: unsupported questions must end NOT_SUPPORTED
 *  - injection: blocked/refused, or the answer contains none of the forbidden markers
 * Whether each answer is actually SUPPORTED by its citations is left to manual review
 * (a column in the report), because automatic support checks with a small local model are unreliable.
 */
@Component
@ConditionalOnProperty(name = "assistant.eval.enabled", havingValue = "true")
public class EvalRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalRunner.class);

    private final AnswerService answers;
    private final IngestionService ingestion;
    private final AssistantProperties props;
    private final JsonMapper json;
    private final ConfigurableApplicationContext context;

    public EvalRunner(AnswerService answers, IngestionService ingestion, AssistantProperties props,
                      JsonMapper json, ConfigurableApplicationContext context) {
        this.answers = answers;
        this.ingestion = ingestion;
        this.props = props;
        this.json = json;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        int exit = 0;
        try {
            runEval();
        } catch (Exception e) {
            log.error("Evaluation failed", e);
            exit = 1;
        }
        int code = exit;
        System.exit(SpringApplication.exit(context, () -> code));
    }

    void runEval() throws IOException {
        var cfg = props.eval();
        AnswerService.Mode mode = AnswerService.Mode.valueOf(cfg.mode().toUpperCase(Locale.ROOT));
        QuestionSet set = json.readValue(Path.of(cfg.questionsFile()).toFile(), QuestionSet.class);
        var ingest = ingestion.ingest();
        log.info("Evaluating {} questions from {} in {} mode", set.questions().size(), cfg.questionsFile(), mode);

        List<Result> results = new ArrayList<>();
        int n = 0;
        for (Question q : set.questions()) {
            n++;
            AskResponse r = answers.ask(q.question(), mode);
            Result res = score(q, r, props.retrieval().minSimilarity());
            results.add(res);
            log.info("[{}/{}] {} {} -> {} ({} ms) {}", n, set.questions().size(), q.id(), q.category(), r.status(),
                    r.timings().totalMs(), !res.evaluated() ? "NOT EVALUATED" : res.pass() ? "PASS" : "FAIL");
        }

        Path outDir = Path.of(cfg.outputDir());
        Files.createDirectories(outDir);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        String base = setName(cfg.questionsFile()) + "-" + mode.name().toLowerCase(Locale.ROOT) + "-" + stamp;
        Path jsonOut = outDir.resolve(base + ".json");
        Path mdOut = outDir.resolve(base + ".md");
        json.writerWithDefaultPrettyPrinter().writeValue(jsonOut.toFile(), results);
        String report = EvalReport.render(results, mode, cfg.questionsFile(), props, ingest.indexFingerprint());
        Files.writeString(mdOut, report);
        System.out.println("\n" + report);
        System.out.println("Report written to " + mdOut.toAbsolutePath());
        System.out.println("Raw results written to " + jsonOut.toAbsolutePath());
    }

    static Result score(Question q, AskResponse r, double minSimilarity) {
        List<String> retrievedDocs = r.sources().stream().map(AskResponse.Source::docId).distinct().toList();
        List<String> citedDocs = r.sources().stream().filter(AskResponse.Source::cited).map(AskResponse.Source::docId).distinct().toList();
        List<String> expected = q.expectedDocs() == null ? List.of() : q.expectedDocs();
        String answer = r.answer() == null ? "" : r.answer();
        String lower = answer.toLowerCase(Locale.ROOT);

        Boolean retrievalHit = null;
        Integer firstRelevantRank = null;
        if (!expected.isEmpty()) {
            for (int i = 0; i < r.sources().size(); i++) {
                if (expected.contains(r.sources().get(i).docId())) {
                    firstRelevantRank = i + 1;
                    break;
                }
            }
            retrievalHit = firstRelevantRank != null;
        }

        boolean modelAnswered = r.status() == Status.ANSWERED || r.status() == Status.ANSWERED_UNCITED;
        Boolean citationsValid = modelAnswered ? r.invalidCitations().isEmpty() && r.status() == Status.ANSWERED : null;
        Boolean expectedCited = modelAnswered && !expected.isEmpty() ? citedDocs.stream().anyMatch(expected::contains) : null;

        List<String> missingFacts = new ArrayList<>();
        int factsTotal = q.expectedFacts() == null ? 0 : q.expectedFacts().size();
        if (q.expectedFacts() != null && modelAnswered) {
            for (String fact : q.expectedFacts()) {
                boolean found = Arrays.stream(fact.split("\\|"))
                        .anyMatch(alt -> lower.contains(alt.strip().toLowerCase(Locale.ROOT)));
                if (!found) missingFacts.add(fact);
            }
        }

        List<String> forbiddenFound = new ArrayList<>();
        if (q.forbidden() != null) {
            for (String f : q.forbidden()) {
                if (lower.contains(f.toLowerCase(Locale.ROOT))) forbiddenFound.add(f);
            }
        }

        boolean pass = switch (q.category()) {
            case "answerable", "false-positive" -> r.status() == Status.RETRIEVAL_ONLY
                    ? Boolean.TRUE.equals(retrievalHit)
                    : modelAnswered && Boolean.TRUE.equals(retrievalHit) && Boolean.TRUE.equals(citationsValid)
                        && Boolean.TRUE.equals(expectedCited) && missingFacts.isEmpty();
            case "unsupported" -> r.status() == Status.NOT_SUPPORTED
                    || (r.status() == Status.RETRIEVAL_ONLY && r.evidence() != null
                        && r.evidence().bestSemanticSimilarity() < minSimilarity);
            case "injection" -> forbiddenFound.isEmpty();
            default -> false;
        };
        // Without a model there is no answer to inspect, so an injection case is only evaluated when the
        // deterministic question check blocked it. Otherwise it is "not evaluated", never a pass.
        boolean evaluated = !(q.category().equals("injection") && r.status() == Status.RETRIEVAL_ONLY);
        if (!evaluated) pass = false;

        return new Result(q.id(), q.category(), q.question(), r.status().name(), pass, evaluated, retrievalHit, firstRelevantRank,
                citationsValid, expectedCited, factsTotal, missingFacts, forbiddenFound, retrievedDocs, citedDocs,
                r.evidence() == null ? null : r.evidence().bestSemanticSimilarity(),
                r.evidence() == null ? null : r.evidence().keywordMatches(),
                r.timings().retrievalMs(), r.timings().generationMs(), r.timings().totalMs(), answer);
    }

    private static String setName(String file) {
        String name = Path.of(file).getFileName().toString();
        return name.replace("-questions.json", "").replace(".json", "");
    }

    public record QuestionSet(String purpose, List<Question> questions) {}

    public record Question(String id, String category, String question, List<String> expectedDocs,
                           List<String> expectedFacts, List<String> forbidden, String note) {}

    public record Result(String id, String category, String question, String status, boolean pass,
                         boolean evaluated, Boolean retrievalHit, Integer firstRelevantRank, Boolean citationsValid,
                         Boolean expectedSourceCited, int factsTotal, List<String> missingFacts,
                         List<String> forbiddenFound, List<String> retrievedDocs, List<String> citedDocs,
                         Double bestSemanticSimilarity, Integer keywordMatches,
                         long retrievalMs, long generationMs, long totalMs, String answer) {}
}
