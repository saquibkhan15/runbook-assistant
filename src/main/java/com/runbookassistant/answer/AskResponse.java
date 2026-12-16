package com.runbookassistant.answer;

import java.util.List;

public record AskResponse(
        String question,
        Status status,
        String answer,
        String statusDetail,
        List<Source> sources,
        List<Integer> invalidCitations,
        Timings timings,
        String chatModel,
        Evidence evidence) {

    public enum Status {
        /** Model answered with at least one valid citation. */
        ANSWERED,
        /** Model answered but cited nothing valid: shown with a warning. */
        ANSWERED_UNCITED,
        /** Refused: retrieval gate (weak evidence) or the model replied NOT_SUPPORTED. */
        NOT_SUPPORTED,
        /** Question blocked by the injection pattern check. */
        BLOCKED_INJECTION,
        /** Retrieval-only mode: sources shown, no model call. Labelled as a baseline. */
        RETRIEVAL_ONLY
    }

    /** One retrieved chunk as shown to the user, with whether the answer cited it. */
    public record Source(String id, String docId, String docTitle, String docType, String heading, String excerpt,
                         boolean cited, double vectorSimilarity, int vectorRank, int keywordRank, double fusedScore) {}

    public record Timings(long retrievalMs, long generationMs, long totalMs) {}

    /** Signals the evidence gate used (null when retrieval did not run). */
    public record Evidence(double bestSemanticSimilarity, int keywordMatches) {}
}
