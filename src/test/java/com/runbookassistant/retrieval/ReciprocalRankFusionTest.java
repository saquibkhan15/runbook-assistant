package com.runbookassistant.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReciprocalRankFusionTest {

    @Test
    void chunkFoundByBothSearchesRanksFirst() {
        var vector = List.of(hit(1, 0.9, "RB-001", 1), hit(2, 0.8, "RB-001", 2));
        var keyword = List.of(hit(3, 0.5, "RB-002", 1), hit(2, 0.4, "RB-001", 2));

        var fused = HybridRetriever.fuse(vector, keyword, 60);

        assertThat(fused).extracting(HybridRetriever.Fused::chunkId).containsExactly(2L, 1L, 3L);
        var top = fused.getFirst();
        assertThat(top.vectorRank()).isEqualTo(2);
        assertThat(top.keywordRank()).isEqualTo(2);
        assertThat(top.score()).isCloseTo(2.0 / 62, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(top.vectorSimilarity()).isEqualTo(0.8);
    }

    @Test
    void tiesAreBrokenByDocumentAndSectionNotByDatabaseRowId() {
        // Rank 1 in each list gives two identical fused scores. Row IDs are chosen so that ordering by
        // row ID would put INC-2077 first; the stable key must put INC-2077 before RB-005 regardless.
        var vector = List.of(hit(900, 0.8, "RB-005", 2));
        var keyword = List.of(hit(100, 0.5, "INC-2077", 1));
        var fusedA = HybridRetriever.fuse(vector, keyword, 60);
        // Same chunks after a re-index: new row IDs, reversed relative order.
        var fusedB = HybridRetriever.fuse(List.of(hit(5, 0.8, "RB-005", 2)), List.of(hit(6, 0.5, "INC-2077", 1)), 60);

        assertThat(fusedA).extracting(HybridRetriever.Fused::stableKey).containsExactly("INC-2077#0001", "RB-005#0002");
        assertThat(fusedB).extracting(HybridRetriever.Fused::stableKey).containsExactly("INC-2077#0001", "RB-005#0002");
    }

    @Test
    void keywordOnlyHitHasNoSemanticScore() {
        var fused = HybridRetriever.fuse(List.of(), List.of(hit(7, 1.0, "RB-003", 1)), 60);
        assertThat(fused).singleElement().satisfies(f -> {
            assertThat(f.vectorRank()).isZero();
            assertThat(f.keywordRank()).isEqualTo(1);
        });
    }

    private static ChunkSearchRepository.Hit hit(long id, double score, String docId, int ordinal) {
        return new ChunkSearchRepository.Hit(id, score, ChunkSearchRepository.stableKey(docId, ordinal));
    }
}
