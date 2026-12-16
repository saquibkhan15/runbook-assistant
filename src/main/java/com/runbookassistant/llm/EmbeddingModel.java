package com.runbookassistant.llm;

import java.util.List;

/** Port for embeddings. Query and document texts are embedded differently by some models. */
public interface EmbeddingModel {
    float[] embedQuery(String text);

    List<float[]> embedDocuments(List<String> texts);

    String embeddingModelName();

    int dimensions();
}
