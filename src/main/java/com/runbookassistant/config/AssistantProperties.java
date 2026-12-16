package com.runbookassistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * All tunable settings in one place (bound from application.yml, prefix "assistant").
 */
@ConfigurationProperties(prefix = "assistant")
public record AssistantProperties(
        String corpusDir,
        boolean ingestOnStartup,
        int chunkMaxChars,
        Retrieval retrieval,
        Ollama ollama,
        Eval eval) {

    public record Retrieval(
            int topK,            // chunks passed to the model
            int candidateK,      // candidates fetched from each search before fusion
            int rrfK,            // Reciprocal Rank Fusion constant
            double minSimilarity // below this (and no keyword hit) we refuse without calling the model
    ) {}

    public record Ollama(
            String baseUrl,
            String chatModel,
            String embeddingModel,
            int embeddingDimensions,
            String queryPrefix,     // nomic-embed-text expects task prefixes
            String documentPrefix,
            boolean disableThinking,
            int numCtx,
            int numPredict,
            double temperature,
            int timeoutSeconds,
            boolean warmUp) {}

    public record Eval(
            boolean enabled,
            String questionsFile,
            String mode,            // FULL or RETRIEVAL_ONLY
            String outputDir) {}
}
