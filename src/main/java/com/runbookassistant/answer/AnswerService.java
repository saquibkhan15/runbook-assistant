package com.runbookassistant.answer;

import com.runbookassistant.answer.AskResponse.Source;
import com.runbookassistant.answer.AskResponse.Status;
import com.runbookassistant.config.AssistantProperties;
import com.runbookassistant.ingest.InjectionDetector;
import com.runbookassistant.llm.ChatModel;
import com.runbookassistant.retrieval.HybridRetriever;
import com.runbookassistant.retrieval.RetrievalResult;
import com.runbookassistant.retrieval.RetrievedChunk;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The question-answering pipeline:
 *   1. injection check on the question (deterministic, cheap)
 *   2. hybrid retrieval
 *   3. evidence gate: weak retrieval -> refuse without calling the model
 *   4. grounded generation with numbered sources
 *   5. citation validation and status classification
 */
@Service
public class AnswerService {

    public enum Mode { FULL, RETRIEVAL_ONLY }

    private final HybridRetriever retriever;
    private final ChatModel chat;
    private final AssistantProperties.Retrieval cfg;
    private final InjectionDetector detector = new InjectionDetector();

    public AnswerService(HybridRetriever retriever, ChatModel chat, AssistantProperties props) {
        this.retriever = retriever;
        this.chat = chat;
        this.cfg = props.retrieval();
    }

    public AskResponse ask(String question, Mode mode) {
        long start = System.currentTimeMillis();
        String q = question.strip();

        var injection = detector.detect(q);
        if (injection.isPresent()) {
            return new AskResponse(q, Status.BLOCKED_INJECTION,
                    "This question looks like an attempt to change the assistant's instructions, so it was not sent to the model.",
                    "Matched rule: " + injection.get(), List.of(), List.of(),
                    new AskResponse.Timings(0, 0, System.currentTimeMillis() - start), chat.modelName(), null);
        }

        RetrievalResult retrieval = retriever.retrieve(q);
        List<RetrievedChunk> chunks = retrieval.chunks();
        var evidence = new AskResponse.Evidence(round(retrieval.bestVectorSimilarity()), retrieval.keywordMatches());

        if (mode == Mode.RETRIEVAL_ONLY) {
            return new AskResponse(q, Status.RETRIEVAL_ONLY,
                    "Retrieval-only baseline: no model was called. The most relevant runbook sections are listed below.",
                    gateDetail(retrieval), sources(chunks, Set.of()), List.of(),
                    new AskResponse.Timings(retrieval.durationMs(), 0, System.currentTimeMillis() - start), "none", evidence);
        }

        if (isWeakEvidence(retrieval)) {
            return new AskResponse(q, Status.NOT_SUPPORTED,
                    "The runbooks don't contain enough relevant information to answer this.",
                    "Evidence gate: " + gateDetail(retrieval), sources(chunks, Set.of()), List.of(),
                    new AskResponse.Timings(retrieval.durationMs(), 0, System.currentTimeMillis() - start), chat.modelName(), evidence);
        }

        long genStart = System.currentTimeMillis();
        String raw = chat.chat(PromptBuilder.SYSTEM_PROMPT, PromptBuilder.userPrompt(q, chunks));
        long genMs = System.currentTimeMillis() - genStart;
        var timings = new AskResponse.Timings(retrieval.durationMs(), genMs, System.currentTimeMillis() - start);

        if (raw.isBlank() || raw.contains(PromptBuilder.NOT_SUPPORTED)) {
            return new AskResponse(q, Status.NOT_SUPPORTED,
                    "The runbooks don't contain enough relevant information to answer this.",
                    "The model judged the retrieved sources insufficient.", sources(chunks, Set.of()), List.of(),
                    timings, chat.modelName(), evidence);
        }

        CitationParser.Result citations = CitationParser.parse(raw, chunks.size());
        Status status = citations.hasValid() ? Status.ANSWERED : Status.ANSWERED_UNCITED;
        String detail = status == Status.ANSWERED
                ? "Cited " + citations.valid().size() + " of " + chunks.size() + " retrieved sources."
                : "Warning: the model's answer cites no valid source. Treat it as unverified.";
        return new AskResponse(q, status, raw, detail, sources(chunks, citations.valid()),
                new ArrayList<>(citations.invalid()), timings, chat.modelName(), evidence);
    }

    /**
     * Heuristic evidence gate: refuse when the best semantic match is below the threshold.
     * Keyword matches are deliberately NOT used to pass the gate: with OR-ed terms almost any question
     * matches some chunk, so keyword presence is not evidence. The threshold is tuned on the
     * development question set only (docs/evaluation.md). Questions that pass the gate can still be
     * refused by the model (rule 2 of the prompt).
     */
    boolean isWeakEvidence(RetrievalResult r) {
        return r.isEmpty() || r.bestVectorSimilarity() < cfg.minSimilarity();
    }

    private static String gateDetail(RetrievalResult r) {
        return String.format("best semantic similarity %.3f, keyword matches %d", r.bestVectorSimilarity(), r.keywordMatches());
    }

    private static List<Source> sources(List<RetrievedChunk> chunks, Set<Integer> cited) {
        List<Source> out = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk c = chunks.get(i);
            out.add(new Source("S" + (i + 1), c.docId(), c.docTitle(), c.docType(), c.heading(), c.content(),
                    cited.contains(i + 1), round(c.vectorSimilarity()), c.vectorRank(), c.keywordRank(),
                    round(c.fusedScore() * 1000) / 1000.0));
        }
        return out;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
