package com.runbookassistant.retrieval;

/**
 * A chunk returned by hybrid retrieval, with the evidence for why it was selected.
 * vectorRank / keywordRank are 1-based, or 0 if the chunk was not found by that search.
 */
public record RetrievedChunk(
        long chunkId,
        String docId,
        String docTitle,
        String docType,
        String heading,
        String content,
        double vectorSimilarity,
        int vectorRank,
        int keywordRank,
        double fusedScore) {

    public String reference() {
        return docId + " / " + heading;
    }
}
