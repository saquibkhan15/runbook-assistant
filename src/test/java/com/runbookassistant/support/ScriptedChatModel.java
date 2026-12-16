package com.runbookassistant.support;

import com.runbookassistant.llm.ChatModel;

import java.util.concurrent.atomic.AtomicReference;

/** Returns a scripted reply and records the last prompt, so tests can assert on what the model was sent. */
public class ScriptedChatModel implements ChatModel {

    private final AtomicReference<String> reply = new AtomicReference<>("Scale out consumers, up to 16 replicas [S1].");
    private final AtomicReference<String> lastUserPrompt = new AtomicReference<>();
    private volatile int calls;

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        calls++;
        lastUserPrompt.set(userPrompt);
        return reply.get();
    }

    public void reply(String text) {
        reply.set(text);
    }

    public String lastUserPrompt() {
        return lastUserPrompt.get();
    }

    public int calls() {
        return calls;
    }

    public void reset() {
        calls = 0;
        lastUserPrompt.set(null);
        reply.set("Scale out consumers, up to 16 replicas [S1].");
    }

    @Override
    public String modelName() {
        return "scripted-fake";
    }
}
