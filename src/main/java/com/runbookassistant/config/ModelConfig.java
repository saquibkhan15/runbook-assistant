package com.runbookassistant.config;

import com.runbookassistant.llm.OllamaClient;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/** Wires the Ollama adapter as both the ChatModel and the EmbeddingModel. Tests replace it with fakes. */
@Configuration
public class ModelConfig {

    @Bean
    OllamaClient ollamaClient(AssistantProperties props) {
        return new OllamaClient(props.ollama());
    }

    @Bean
    WarmUp ollamaWarmUp(OllamaClient client, AssistantProperties props) {
        return new WarmUp(client, props.ollama().warmUp());
    }

    public record WarmUp(OllamaClient client, boolean enabled) {
        @EventListener(ApplicationReadyEvent.class)
        public void onReady() {
            if (enabled) client.warmUp();
        }
    }
}
