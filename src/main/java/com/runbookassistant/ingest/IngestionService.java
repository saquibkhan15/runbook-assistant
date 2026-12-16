package com.runbookassistant.ingest;

import com.runbookassistant.config.AssistantProperties;
import com.runbookassistant.llm.EmbeddingModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Loads Markdown files from the corpus folder into the knowledge base.
 *
 * Idempotent by design: each document is keyed by its ID and a SHA-256 hash of its content plus the
 * index fingerprint (embedding model, dimensions, chunking settings, preprocessing version).
 * Unchanged documents are skipped, changed ones are replaced, and documents removed from the
 * folder are deleted.
 */
@Service
public class IngestionService {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final AssistantProperties props;
    private final EmbeddingModel embeddings;
    private final DocumentStore store;
    private final TransactionTemplate tx;
    private final MarkdownChunker chunker;
    private final InjectionDetector detector;

    @Autowired
    public IngestionService(AssistantProperties props, EmbeddingModel embeddings, DocumentStore store,
                            TransactionTemplate tx) {
        this(props, embeddings, store, tx, new InjectionDetector());
    }

    /** Allows a different rule set, e.g. to test that a rule change invalidates the index. */
    public IngestionService(AssistantProperties props, EmbeddingModel embeddings, DocumentStore store,
                            TransactionTemplate tx, InjectionDetector detector) {
        this.detector = detector;
        this.props = props;
        this.embeddings = embeddings;
        this.store = store;
        this.tx = tx;
        this.chunker = new MarkdownChunker(props.chunkMaxChars());
    }

    /**
     * Bumped whenever chunking or text preprocessing logic changes, so every document is re-indexed.
     */
    public static final String PREPROCESSING_VERSION = "md-sections-v1";

    /**
     * Identity of the index configuration. A change to any of these invalidates every document hash.
     */
    public String indexFingerprint() {
        return "embedding=" + embeddings.embeddingModelName() + ";dims=" + embeddings.dimensions()
                + ";chunkMaxChars=" + props.chunkMaxChars() + ";preprocessing=" + PREPROCESSING_VERSION
                + ";injectionRules=" + detector.version();
    }

    /**
     * All-or-nothing: every changed document is parsed and embedded first (the slow, failure-prone part,
     * outside any transaction); then all replacements and deletions are applied in ONE transaction.
     * If anything fails, the previous index stays intact.
     */
    public synchronized IngestReport ingest() {
        long start = System.currentTimeMillis();
        Path dir = Path.of(props.corpusDir());
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("Corpus folder not found: " + dir.toAbsolutePath());
        }
        String fingerprint = indexFingerprint();
        Map<String, String> existing = store.existingHashes();
        Set<String> seen = new HashSet<>();
        int unchanged = 0;
        List<PendingDocument> pending = new ArrayList<>();
        List<String> quarantined = new ArrayList<>();

        // Phase 1: parse + embed (no transaction open)
        for (Path file : markdownFiles(dir)) {
            String text = read(file);
            ParsedDocument doc = chunker.parse(dir.relativize(file).toString().replace('\\', '/'), text);
            if (!seen.add(doc.docId())) {
                throw new IllegalStateException("Duplicate document id " + doc.docId() + " in " + file);
            }
            String hash = sha256(fingerprint + "\n" + text);
            if (hash.equals(existing.get(doc.docId()))) {
                unchanged++;
                continue;
            }
            List<float[]> vectors = embeddings.embedDocuments(
                    doc.sections().stream().map(s -> s.indexedText(doc.title())).toList());
            List<DocumentStore.ChunkToStore> chunks = new ArrayList<>();
            for (int i = 0; i < doc.sections().size(); i++) {
                ParsedDocument.Section s = doc.sections().get(i);
                String reason = detector.detect(s.content()).orElse(null);
                if (reason != null) {
                    quarantined.add(doc.docId() + " / " + s.heading() + " (" + reason + ")");
                    log.warn("Quarantined chunk {} '{}': {}", doc.docId(), s.heading(), reason);
                }
                chunks.add(new DocumentStore.ChunkToStore(s, vectors.get(i), reason));
            }
            pending.add(new PendingDocument(doc, hash, chunks, existing.containsKey(doc.docId())));
        }
        List<String> toDelete = existing.keySet().stream().filter(id -> !seen.contains(id)).toList();

        // Phase 2: apply everything atomically
        tx.executeWithoutResult(status -> {
            for (PendingDocument p : pending) {
                store.replace(p.doc(), p.hash(), embeddings.embeddingModelName(), p.chunks());
            }
            toDelete.forEach(store::delete);
        });

        int added = (int) pending.stream().filter(p -> !p.existed()).count();
        int updated = pending.size() - added;
        int chunkCount = pending.stream().mapToInt(p -> p.chunks().size()).sum();
        IngestReport report = new IngestReport(added, updated, unchanged, toDelete.size(), chunkCount,
                quarantined, fingerprint, System.currentTimeMillis() - start);
        log.info("Ingestion finished: {}", report);
        return report;
    }

    private record PendingDocument(ParsedDocument doc, String hash, List<DocumentStore.ChunkToStore> chunks,
                                   boolean existed) {}

    private static List<Path> markdownFiles(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(p -> p.toString().endsWith(".md")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record IngestReport(int added, int updated, int unchanged, int removed, int chunksWritten,
                               List<String> quarantined, String indexFingerprint, long durationMs) {}
}
