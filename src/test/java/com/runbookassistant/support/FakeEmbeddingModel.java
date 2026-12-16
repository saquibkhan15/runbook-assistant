package com.runbookassistant.support;

import com.runbookassistant.llm.EmbeddingModel;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic stand-in for the real embedding model: a hashed bag of words, L2-normalised.
 * Texts that share words get similar vectors, which is enough to test the pipeline mechanics.
 * It says nothing about real retrieval quality: that is measured only with the real model.
 */
public class FakeEmbeddingModel implements EmbeddingModel {

    private static final Set<String> STOP = Set.of("the", "a", "an", "is", "are", "and", "or", "of", "to", "in",
            "what", "how", "do", "i", "should", "it", "for", "on", "with", "does", "why", "be", "when", "this", "that");

    private final String name;

    public FakeEmbeddingModel() {
        this("fake-embed-v1");
    }

    public FakeEmbeddingModel(String name) {
        this.name = name;
    }

    @Override
    public float[] embedQuery(String text) {
        return embed(text);
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        return texts.stream().map(this::embed).toList();
    }

    private float[] embed(String text) {
        float[] v = new float[768];
        for (String token : text.toLowerCase(Locale.ROOT).split("[^a-z0-9-]+")) {
            if (token.length() < 2 || STOP.contains(token)) continue;
            v[Math.floorMod(token.hashCode(), v.length)] += 1f;
        }
        double norm = 0;
        for (float x : v) norm += x * x;
        norm = Math.sqrt(norm);
        if (norm == 0) {
            v[0] = 1f;
            return v;
        }
        for (int i = 0; i < v.length; i++) v[i] /= (float) norm;
        return v;
    }

    @Override
    public String embeddingModelName() {
        return name;
    }

    @Override
    public int dimensions() {
        return 768;
    }
}
