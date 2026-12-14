package com.ap0stole.sheetsmith.llm;

import com.ap0stole.sheetsmith.domain.dto.LlmSettingsDto;
import io.github.mishastoyanov.llmprofiles.LlmProperties;
import io.github.mishastoyanov.llmprofiles.LlmSettings;
import io.github.mishastoyanov.llmprofiles.Reasoning;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static com.ap0stole.sheetsmith.llm.SettingsLlmConfigSource.CHAT;
import static com.ap0stole.sheetsmith.llm.SettingsLlmConfigSource.PLANNER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the saved settings become in the registry. A wrong vendor type or base URL here is a call that
 * reaches the wrong company, so each provider is pinned.
 */
class SettingsLlmConfigSourceTest {

    @Test
    @DisplayName("local settings declare one ollama vendor and both profiles on it")
    void local() {
        LlmSettings settings = SettingsLlmConfigSource.from(
                LlmSettingsDto.defaults("http://localhost:11434", "gemma4:12b"));

        assertThat(settings.vendors()).containsOnlyKeys("ollama");
        LlmProperties.Vendor vendor = settings.vendors().get("ollama");
        assertThat(vendor.type()).isEqualTo("ollama");
        assertThat(vendor.baseUrl()).isEqualTo("http://localhost:11434");
        assertThat(vendor.timeout()).isEqualTo(SettingsLlmConfigSource.ANSWER_TIMEOUT);
        assertThat(vendor.maxRetries()).isEqualTo(SettingsLlmConfigSource.LOCAL_RETRIES);
        assertThat(settings.profiles()).containsOnlyKeys(PLANNER, CHAT);
        assertThat(settings.profiles().get(PLANNER).model()).isEqualTo("gemma4:12b");
        assertThat(settings.profiles().get(CHAT).tags()).containsEntry("feature", CHAT);
    }

    @ParameterizedTest(name = "{0} → {1} {2}")
    @CsvSource(nullValues = "null", value = {
            "OPENAI,   openai-compatible, null",
            "GEMINI,   openai-compatible, https://generativelanguage.googleapis.com/v1beta/openai",
            "DEEPSEEK, openai-compatible, https://api.deepseek.com",
            "CLAUDE,   anthropic,         null"
    })
    @DisplayName("each cloud provider reaches its own endpoint with its own key")
    void cloudVendor(String provider, String type, String baseUrl) {
        LlmSettings settings = SettingsLlmConfigSource.from(cloudSettings(provider, "sk-test", "some-model"));

        LlmProperties.Vendor vendor = settings.vendors().values().iterator().next();
        assertThat(settings.vendors()).hasSize(1);
        assertThat(vendor.type()).isEqualTo(type);
        assertThat(vendor.baseUrl()).isEqualTo(baseUrl);
        assertThat(vendor.apiKey()).isEqualTo("sk-test");
        assertThat(vendor.timeout()).isEqualTo(SettingsLlmConfigSource.ANSWER_TIMEOUT);
        assertThat(settings.profiles().get(PLANNER).model()).isEqualTo("some-model");
    }

    @Test
    @DisplayName("Claude keeps a token ceiling and does not think, so the reply stays one JSON object")
    void claudeOptions() {
        LlmProperties.Profile planner = SettingsLlmConfigSource.from(cloudSettings("CLAUDE", "sk-test", "claude-x"))
                .profiles().get(PLANNER);

        assertThat(planner.maxTokens()).isEqualTo(SettingsLlmConfigSource.ANTHROPIC_MAX_TOKENS);
        assertThat(planner.reasoning()).isEqualTo(Reasoning.OFF);
    }

    @Test
    @DisplayName("a cloud provider without a key declares nothing rather than a vendor that cannot be built")
    void missingKey() {
        assertThat(SettingsLlmConfigSource.from(cloudSettings("OPENAI", " ", "gpt-x"))).isEqualTo(LlmSettings.EMPTY);
        assertThat(SettingsLlmConfigSource.from(cloudSettings("NOBODY", "sk", "m"))).isEqualTo(LlmSettings.EMPTY);
    }

    private static LlmSettingsDto cloudSettings(String provider, String key, String model) {
        return new LlmSettingsDto("CLOUD", null,
                new LlmSettingsDto.CloudSettings(provider, Map.of(provider, key), Map.of(provider, model)));
    }
}
