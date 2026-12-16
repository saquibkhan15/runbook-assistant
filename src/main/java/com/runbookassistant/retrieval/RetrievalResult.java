package com.runbookassistant.retrieval;

import java.util.List;

/** Output of one retrieval: the fused top chunks plus signals used by the refusal gate. */
public record RetrievalResult(List<RetrievedChunk> chunks, double bestVectorSimilarity, int keywordMatches,
                              long durationMs) {
    public boolean isEmpty() {
        return chunks.isEmpty();
    }
}
