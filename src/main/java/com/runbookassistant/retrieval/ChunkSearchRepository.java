package com.runbookassistant.retrieval;

import com.runbookassistant.ingest.VectorFormat;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/** Read side: the two searches that hybrid retrieval combines. Quarantined chunks are never returned. */
@Repository
public class ChunkSearchRepository {

    private final JdbcClient jdbc;

    public ChunkSearchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Semantic search: cosine similarity (1 - cosine distance) over the HNSW index. */
    public List<Hit> vectorSearch(float[] query, int limit) {
        return jdbc.sql("""
                        SELECT c.id, 1 - (c.embedding <=> ?::vector) AS score, d.doc_id, c.ordinal
                        FROM chunks c JOIN documents d ON d.id = c.document_id
                        WHERE NOT c.quarantined
                        ORDER BY c.embedding <=> ?::vector, d.doc_id, c.ordinal
                        LIMIT ?""")
                .params(VectorFormat.toLiteral(query), VectorFormat.toLiteral(query), limit)
                .query((rs, i) -> new Hit(rs.getLong(1), rs.getDouble(2), stableKey(rs.getString(3), rs.getInt(4))))
                .list();
    }

    /**
     * Keyword search with PostgreSQL full-text search. websearch_to_tsquery requires all terms by
     * default, which is too strict for natural questions, so the terms are OR-ed and ranked by
     * ts_rank_cd (chunks matching more terms, closer together, rank higher).
     */
    public List<Hit> keywordSearch(String question, int limit) {
        return jdbc.sql("""
                        WITH q AS (
                          SELECT NULLIF(replace(plainto_tsquery('english', ?)::text, '&', '|'), '')::tsquery AS query
                        )
                        SELECT c.id, ts_rank_cd(c.tsv, q.query) AS score, d.doc_id, c.ordinal
                        FROM chunks c JOIN documents d ON d.id = c.document_id, q
                        WHERE q.query IS NOT NULL AND NOT c.quarantined AND c.tsv @@ q.query
                        ORDER BY score DESC, d.doc_id, c.ordinal
                        LIMIT ?""")
                .params(question, limit)
                .query((rs, i) -> new Hit(rs.getLong(1), rs.getDouble(2), stableKey(rs.getString(3), rs.getInt(4))))
                .list();
    }

    public List<ChunkRow> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return jdbc.sql("""
                        SELECT c.id, d.doc_id, d.title, d.doc_type, c.heading, c.content
                        FROM chunks c JOIN documents d ON d.id = c.document_id
                        WHERE c.id IN (:ids)""")
                .param("ids", ids)
                .query((rs, i) -> new ChunkRow(rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6)))
                .list();
    }

    /**
     * Tie-breaker that survives re-indexing: document ID and section position, not the database
     * row ID (which changes every time a document is re-inserted).
     */
    static String stableKey(String docId, int ordinal) {
        return docId + "#" + String.format("%04d", ordinal);
    }

    public record Hit(long chunkId, double score, String stableKey) {}

    public record ChunkRow(long id, String docId, String title, String docType, String heading, String content) {}
}
