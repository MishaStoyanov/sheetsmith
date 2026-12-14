package com.ap0stole.sheetsmith.llm;

import io.github.mishastoyanov.llmprofiles.LlmOptionsCustomizer;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * What a call to a local model needs and a profile cannot say. Left to itself Ollama sizes the
 * context by the card's memory, which on 12 GB is too small for the action catalog: the prompt is
 * cut and the answer runs out of room. The values are the ones {@code application-ollama.yaml} names.
 */
@Component
public class LocalModelOptions implements LlmOptionsCustomizer {

    private final int contextTokens;
    private final int answerTokens;
    private final double temperature;
    private final String keepAlive;

    public LocalModelOptions(@Value("${spring.ai.ollama.chat.options.num-ctx:8192}") int contextTokens,
                             @Value("${spring.ai.ollama.chat.options.num-predict:2048}") int answerTokens,
                             @Value("${spring.ai.ollama.chat.options.temperature:0.0}") double temperature,
                             @Value("${spring.ai.ollama.chat.options.keep-alive:30m}") String keepAlive) {
        this.contextTokens = contextTokens;
        this.answerTokens = answerTokens;
        this.temperature = temperature;
        this.keepAlive = keepAlive;
    }

    @Override
    public void customize(String profile, ChatOptions.Builder<?> options) {
        if (options instanceof OllamaChatOptions.Builder ollama) {
            ollama.numCtx(contextTokens);
            ollama.numPredict(answerTokens);
            ollama.temperature(temperature);
            ollama.keepAlive(keepAlive);
            // Both flows want one JSON object; thinking spends the answer's room before writing it.
            ollama.disableThinking();
            if (SettingsLlmConfigSource.CHAT.equals(profile)) {
                // A chat step is one JSON object. Left free, a model can answer in its own
                // tool-call markup, which Ollama strips, and the reply arrives empty.
                ollama.format("json");
            }
        }
    }
}
