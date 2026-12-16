package com.runbookassistant.llm;

/** Port for text generation. The local implementation is Ollama; the AWS design swaps in Bedrock. */
public interface ChatModel {
    String chat(String systemPrompt, String userPrompt);

    String modelName();
}
