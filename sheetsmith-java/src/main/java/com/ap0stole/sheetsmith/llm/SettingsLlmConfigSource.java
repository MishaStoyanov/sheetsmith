package com.ap0stole.sheetsmith.llm;

import com.ap0stole.sheetsmith.domain.dto.LlmSettingsDto;
import com.ap0stole.sheetsmith.services.LlmSettingsService;
import io.github.mishastoyanov.llmprofiles.LlmConfigSource;
import io.github.mishastoyanov.llmprofiles.LlmProperties;
import io.github.mishastoyanov.llmprofiles.LlmSettings;
import io.github.mishastoyanov.llmprofiles.Reasoning;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns the settings saved in the UI into the vendor and the two profiles the starter calls.
 * <p>
 * Only the vendor in force is declared: one that is not in use may have no key yet, and a vendor
 * the registry cannot build would stop the refresh for the one that can. When the settings in force
 * cannot make a vendor at all, nothing is declared and {@link LlmClientFactory} says why.
 */
@Component
public class SettingsLlmConfigSource implements LlmConfigSource {

    /** The profile the improve flow plans with. */
    public static final String PLANNER = "planner";
    /** The profile the chat agent decides its next step with. */
    public static final String CHAT = "chat";

    /** Room for a plan over a wide sheet; Anthropic refuses a request that does not name a ceiling. */
    static final int ANTHROPIC_MAX_TOKENS = 8192;

    /**
     * How long one answer may take. A local model is loaded from disk on its first call and writes a
     * long plan slowly, and the HTTP client's own default gives up long before that.
     */
    static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(10);

    /** A retry makes a local model generate the same answer again on the same graphics card. */
    static final int LOCAL_RETRIES = 1;

    private static final String GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai";
    private static final String DEEPSEEK_BASE_URL = "https://api.deepseek.com";

    private final LlmSettingsService settingsService;

    public SettingsLlmConfigSource(LlmSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @Override
    public LlmSettings load() {
        return from(settingsService.active());
    }

    static LlmSettings from(LlmSettingsDto settings) {
        Engine engine = engineOf(settings);
        if (engine == null) {
            return LlmSettings.EMPTY;
        }
        Map<String, LlmProperties.Profile> profiles = new LinkedHashMap<>();
        profiles.put(PLANNER, engine.profile(PLANNER));
        profiles.put(CHAT, engine.profile(CHAT));
        return new LlmSettings(Map.of(engine.vendorName(), engine.vendor()), profiles, null);
    }

    /** Null when the settings in force name no model, or a cloud vendor with no key. */
    static Engine engineOf(LlmSettingsDto settings) {
        if (settings == null) {
            return null;
        }
        if (LlmEngine.CLOUD.equals(settings.providerMode())) {
            LlmSettingsDto.CloudSettings cloud = settings.cloud();
            if (cloud == null || cloud.activeProvider() == null) {
                return null;
            }
            String provider = cloud.activeProvider();
            String apiKey = cloud.apiKeys() == null ? null : cloud.apiKeys().get(provider);
            String model = cloud.models() == null ? null : cloud.models().get(provider);
            if (isBlank(apiKey) || isBlank(model)) {
                return null;
            }
            return switch (provider) {
                // All three speak the OpenAI wire protocol; a null base URL is OpenAI's own.
                case "OPENAI" -> new Engine("openai", vendor("openai-compatible", apiKey, null), model, null, null);
                case "GEMINI" -> new Engine("gemini", vendor("openai-compatible", apiKey, GEMINI_BASE_URL), model, null, null);
                case "DEEPSEEK" -> new Engine("deepseek", vendor("openai-compatible", apiKey, DEEPSEEK_BASE_URL), model, null, null);
                // Thinking is off because both callers want one JSON object back: with it on, the
                // reply can lead with a reasoning block and leave the text empty.
                case "CLAUDE" -> new Engine("claude", vendor("anthropic", apiKey, null), model,
                        ANTHROPIC_MAX_TOKENS, Reasoning.OFF);
                default -> null;
            };
        }
        LlmSettingsDto.LocalSettings local = settings.local();
        if (local == null || isBlank(local.baseUrl()) || isBlank(local.model())) {
            return null;
        }
        return new Engine("ollama", vendor("ollama", null, local.baseUrl()), local.model(), null, null);
    }

    private static LlmProperties.Vendor vendor(String type, String apiKey, String baseUrl) {
        Integer retries = "ollama".equals(type) ? LOCAL_RETRIES : null;
        return new LlmProperties.Vendor(type, apiKey, baseUrl, null, ANSWER_TIMEOUT, retries);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** The vendor in force and how both profiles call it; they differ only in what they are tagged. */
    record Engine(String vendorName, LlmProperties.Vendor vendor, String model,
                  Integer maxTokens, Reasoning reasoning) {

        LlmProperties.Profile profile(String feature) {
            return new LlmProperties.Profile(vendorName, model, null, maxTokens, reasoning,
                    null, null, null, Map.of("feature", feature));
        }
    }
}
