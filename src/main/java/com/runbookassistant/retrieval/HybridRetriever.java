package com.runbookassistant.retrieval;

import com.runbookassistant.config.AssistantProperties;
import com.runbookassistant.llm.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Hybrid retrieval: semantic (pgvector) and keyword (full-text) searches run independently and are
 * merged with Reciprocal Rank Fusion: score = sum over searches of 1 / (k + rank).
 * RRF uses ranks, not raw scores, so the two scores (cosine vs ts_rank) never need calibrating
 * against each other.
 */
@Service
public class HybridRetriever {

    private final EmbeddingModel embeddings;
    private final ChunkSearchRepository repository;
    private final AssistantProperties.Retrieval cfg;

    public HybridRetriever(EmbeddingModel embeddings, ChunkSearchRepository repository, AssistantProperties props) {
        this.embeddings = embeddings;
        this.repository = repository;
        this.cfg = props.retrieval();
    }

    public RetrievalResult retrieve(String question) {
        long start = System.currentTimeMillis();
        List<ChunkSearchRepository.Hit> vectorHits = repository.vectorSearch(embeddings.embedQuery(question), cfg.candidateK());
        List<ChunkSearchRepository.Hit> keywordHits = repository.keywordSearch(question, cfg.candidateK());

        List<Fused> fused = fuse(vectorHits, keywordHits, cfg.rrfK());
        List<Fused> top = fused.subList(0, Math.min(cfg.topK(), fused.size()));
        Map<Long, ChunkSearchRepository.ChunkRow> rows = repository.findByIds(top.stream().map(Fused::chunkId).toList())
                .stream().collect(Collectors.toMap(ChunkSearchRepository.ChunkRow::id, Function.identity()));

        List<RetrievedChunk> chunks = new ArrayList<>();
        for (Fused f : top) {
            var r = rows.get(f.chunkId());
            if (r == null) continue;
            chunks.add(new RetrievedChunk(r.id(), r.docId(), r.title(), r.docType(), r.heading(), r.content(),
                    f.vectorSimilarity(), f.vectorRank(), f.keywordRank(), f.score()));
        }
        double best = vectorHits.isEmpty() ? 0.0 : vectorHits.getFirst().score();
        return new RetrievalResult(chunks, best, keywordHits.size(), System.currentTimeMillis() - start);
    }

    /** Reciprocal Rank Fusion. Package-private for unit testing. */
    static List<Fused> fuse(List<ChunkSearchRepository.Hit> vectorHits, List<ChunkSearchRepository.Hit> keywordHits, int k) {
        Map<Long, Fused> byId = new HashMap<>();
        for (int i = 0; i < vectorHits.size(); i++) {
            var h = vectorHits.get(i);
            int rank = i + 1;
            byId.merge(h.chunkId(), new Fused(h.chunkId(), h.stableKey(), 1.0 / (k + rank), h.score(), rank, 0),
                    Fused::combine);
        }
        for (int i = 0; i < keywordHits.size(); i++) {
            var h = keywordHits.get(i);
            int rank = i + 1;
            byId.merge(h.chunkId(), new Fused(h.chunkId(), h.stableKey(), 1.0 / (k + rank), 0.0, 0, rank),
                    Fused::combine);
        }
        return byId.values().stream()
                // Equal fused scores are common (e.g. rank 1 in one list vs rank 1 in the other), so ties
                // are broken by document ID and section position, which do not change on re-indexing.
                .sorted(Comparator.comparingDouble(Fused::score).reversed().thenComparing(Fused::stableKey))
                .toList();
    }

    record Fused(long chunkId, String stableKey, double score, double vectorSimilarity, int vectorRank, int keywordRank) {
        Fused combine(Fused other) {
            return new Fused(chunkId, stableKey, score + other.score,
                    Math.max(vectorSimilarity, other.vectorSimilarity),
                    vectorRank > 0 ? vectorRank : other.vectorRank,
                    keywordRank > 0 ? keywordRank : other.keywordRank);
        }
    }
}
