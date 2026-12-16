package com.runbookassistant.llm;

import com.runbookassistant.config.AssistantProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal client for Ollama's REST API (/api/chat and /api/embed).
 * Written directly against the HTTP API so every request the system makes is visible and explainable.
 */
public class OllamaClient implements ChatModel, EmbeddingModel {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);
    private static final int EMBED_BATCH = 16;

    private final AssistantProperties.Ollama cfg;
    private final RestClient http;

    public OllamaClient(AssistantProperties.Ollama cfg) {
        this.cfg = cfg;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(cfg.timeoutSeconds() * 1_000);
        this.http = RestClient.builder().baseUrl(cfg.baseUrl()).requestFactory(factory).build();
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.chatModel());
        body.put("stream", false);
        if (cfg.disableThinking()) {
            body.put("think", false);
        }
        body.put("keep_alive", "30m");
        body.put("options", Map.of(
                "temperature", cfg.temperature(),
                "num_ctx", cfg.numCtx(),
                "num_predict", cfg.numPredict()));
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));

        ChatResponse response = http.post().uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(ChatResponse.class);
        if (response == null || response.message() == null) {
            throw new IllegalStateException("Empty response from Ollama /api/chat");
        }
        return response.message().content() == null ? "" : response.message().content().strip();
    }

    @Override
    public float[] embedQuery(String text) {
        return embed(List.of(cfg.queryPrefix() + text)).getFirst();
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        List<float[]> out = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += EMBED_BATCH) {
            List<String> batch = texts.subList(i, Math.min(texts.size(), i + EMBED_BATCH)).stream()
                    .map(t -> cfg.documentPrefix() + t)
                    .toList();
            out.addAll(embed(batch));
        }
        return out;
    }

    private List<float[]> embed(List<String> inputs) {
        EmbedResponse response = http.post().uri("/api/embed")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("model", cfg.embeddingModel(), "input", inputs, "keep_alive", "30m"))
                .retrieve()
                .body(EmbedResponse.class);
        if (response == null || response.embeddings() == null || response.embeddings().size() != inputs.size()) {
            throw new IllegalStateException("Unexpected response from Ollama /api/embed");
        }
        List<float[]> vectors = new ArrayList<>(inputs.size());
        for (List<Double> e : response.embeddings()) {
            if (e.size() != cfg.embeddingDimensions()) {
                throw new IllegalStateException("Embedding model returned " + e.size()
                        + " dimensions but assistant.ollama.embedding-dimensions is " + cfg.embeddingDimensions());
            }
            float[] v = new float[e.size()];
            for (int i = 0; i < v.length; i++) v[i] = e.get(i).floatValue();
            vectors.add(v);
        }
        return vectors;
    }

    /** Loads both models into memory so the first demo question is not slowed by model loading. */
    public void warmUp() {
        long start = System.currentTimeMillis();
        try {
            embedQuery("warm up");
            chat("Reply with OK.", "OK?");
            log.info("Ollama models warmed up in {} ms", System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("Ollama warm-up failed ({}). Is Ollama running at {}?", e.getMessage(), cfg.baseUrl());
        }
    }

    /** Chat model name (ChatModel). Both ports declare modelName(), so this returns the chat model. */
    @Override
    public String modelName() {
        return cfg.chatModel();
    }

    @Override
    public String embeddingModelName() {
        return cfg.embeddingModel();
    }

    @Override
    public int dimensions() {
        return cfg.embeddingDimensions();
    }

    record ChatResponse(Message message) {}

    record Message(String role, String content) {}

    record EmbedResponse(List<List<Double>> embeddings) {}
}
