package com.runbookassistant.ingest;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Write side of the knowledge base: documents and their chunks in PostgreSQL. */
@Repository
public class DocumentStore {

    private final JdbcClient jdbc;

    public DocumentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, String> existingHashes() {
        return jdbc.sql("SELECT doc_id, content_hash FROM documents")
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getString(2)))
                .list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Replaces a document and all its chunks. Called inside one transaction by IngestionService. */
    public void replace(ParsedDocument doc, String hash, String embeddingModel,
                        List<ChunkToStore> chunks) {
        delete(doc.docId());
        long quarantined = chunks.stream().filter(c -> c.quarantineReason() != null).count();
        Long id = jdbc.sql("""
                        INSERT INTO documents (doc_id, source_path, title, doc_type, content_hash,
                                               embedding_model, chunk_count, quarantined_chunks)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(doc.docId(), doc.sourcePath(), doc.title(), doc.docType(), hash,
                        embeddingModel, chunks.size(), (int) quarantined)
                .query(Long.class).single();
        for (ChunkToStore c : chunks) {
            jdbc.sql("""
                            INSERT INTO chunks (document_id, ordinal, heading, content, indexed_text,
                                                quarantined, quarantine_reason, embedding)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?::vector)""")
                    .params(id, c.section().ordinal(), c.section().heading(), c.section().content(),
                            c.section().indexedText(doc.title()), c.quarantineReason() != null,
                            c.quarantineReason(), VectorFormat.toLiteral(c.embedding()))
                    .update();
        }
    }

    public int delete(String docId) {
        return jdbc.sql("DELETE FROM documents WHERE doc_id = ?").param(docId).update();
    }

    public List<DocumentSummary> list() {
        return jdbc.sql("""
                        SELECT doc_id, title, doc_type, chunk_count, quarantined_chunks, ingested_at::text
                        FROM documents ORDER BY doc_id""")
                .query((rs, i) -> new DocumentSummary(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getString(6)))
                .list();
    }

    public Optional<String> quarantineReason(String docId) {
        return jdbc.sql("""
                        SELECT c.quarantine_reason FROM chunks c JOIN documents d ON d.id = c.document_id
                        WHERE d.doc_id = ? AND c.quarantined LIMIT 1""")
                .param(docId).query(String.class).optional();
    }

    public record ChunkToStore(ParsedDocument.Section section, float[] embedding, String quarantineReason) {}

    public record DocumentSummary(String docId, String title, String docType, int chunkCount,
                                  int quarantinedChunks, String ingestedAt) {}
}
