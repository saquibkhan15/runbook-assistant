package com.runbookassistant.web;

import com.runbookassistant.answer.AnswerService;
import com.runbookassistant.answer.AskResponse;
import com.runbookassistant.config.AssistantProperties;
import com.runbookassistant.ingest.DocumentStore;
import com.runbookassistant.ingest.IngestionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AssistantController {

    private final AnswerService answers;
    private final IngestionService ingestion;
    private final DocumentStore documents;
    private final AssistantProperties props;

    public AssistantController(AnswerService answers, IngestionService ingestion, DocumentStore documents,
                               AssistantProperties props) {
        this.answers = answers;
        this.ingestion = ingestion;
        this.documents = documents;
        this.props = props;
    }

    @PostMapping("/ask")
    public AskResponse ask(@Valid @RequestBody AskRequest request) {
        AnswerService.Mode mode = request.mode() == null ? AnswerService.Mode.FULL : request.mode();
        return answers.ask(request.question(), mode);
    }

    @PostMapping("/reindex")
    public IngestionService.IngestReport reindex() {
        return ingestion.ingest();
    }

    @GetMapping("/documents")
    public List<DocumentStore.DocumentSummary> documents() {
        return documents.list();
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "chatModel", props.ollama().chatModel(),
                "embeddingModel", props.ollama().embeddingModel(),
                "indexFingerprint", ingestion.indexFingerprint(),
                "topK", props.retrieval().topK(),
                "minSimilarity", props.retrieval().minSimilarity());
    }

    public record AskRequest(@NotBlank @Size(max = 1000) String question, AnswerService.Mode mode) {}
}
