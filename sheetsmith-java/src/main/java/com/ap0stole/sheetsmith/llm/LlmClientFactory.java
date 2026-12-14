package com.ap0stole.sheetsmith.llm;

import com.ap0stole.sheetsmith.domain.dto.LlmSettingsDto;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import io.github.mishastoyanov.llmprofiles.LlmProfiles;
import io.github.mishastoyanov.llmprofiles.UnknownProfileException;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hands each caller the model the saved settings name, as a profile of the llm-profiles registry.
 * <p>
 * The registry reads the settings through {@link SettingsLlmConfigSource}. Saving settings does not
 * tell it — the settings service cannot depend on the registry that depends on it — so this class
 * refreshes it on the first call after the settings changed. A vendor whose settings did not
 * change keeps its connection across a refresh.
 */
@Component
public class LlmClientFactory {

    private final LlmProfiles profiles;
    private final AtomicReference<String> loaded = new AtomicReference<>();

    public LlmClientFactory(LlmProfiles profiles) {
        this.profiles = profiles;
    }

    /**
     * @param settings the settings the caller is about to record as the engine of this call
     * @param profile  {@link SettingsLlmConfigSource#PLANNER} or {@link SettingsLlmConfigSource#CHAT}
     */
    public ChatModel getChatModel(LlmSettingsDto settings, String profile) {
        requireUsable(settings);
        String key = fingerprint(settings);
        if (!key.equals(loaded.get())) {
            refresh();
            loaded.set(key);
        }
        try {
            return profiles.profile(profile).asChatModel();
        } catch (UnknownProfileException e) {
            throw new ApiException(ErrorCode.LLM_FAILURE, "No model is configured");
        }
    }

    private void refresh() {
        try {
            profiles.refresh();
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.LLM_FAILURE, "The model settings are not valid: " + e.getMessage());
        }
    }

    /** The messages a user saw before the registry existed, for the same two mistakes. */
    private static void requireUsable(LlmSettingsDto settings) {
        if (!LlmEngine.CLOUD.equals(settings.providerMode())) {
            return;
        }
        LlmSettingsDto.CloudSettings cloud = settings.cloud();
        String provider = cloud == null ? null : cloud.activeProvider();
        String apiKey = cloud == null || cloud.apiKeys() == null ? null : cloud.apiKeys().get(provider);
        String model = cloud == null || cloud.models() == null ? null : cloud.models().get(provider);
        if (apiKey == null || apiKey.isBlank()) {
            throw new ApiException(ErrorCode.LLM_FAILURE, "No API key configured for provider " + provider);
        }
        if (model == null || model.isBlank()) {
            throw new ApiException(ErrorCode.LLM_FAILURE, "No model configured for provider " + provider);
        }
        if (SettingsLlmConfigSource.engineOf(settings) == null) {
            throw new ApiException(ErrorCode.LLM_FAILURE, "Unknown cloud provider: " + provider);
        }
    }

    /** Everything that decides which vendor a call reaches; a hash, so no key sits in a field. */
    private static String fingerprint(LlmSettingsDto settings) {
        SettingsLlmConfigSource.Engine engine = SettingsLlmConfigSource.engineOf(settings);
        if (engine == null) {
            return "none";
        }
        return engine.vendorName() + ":" + engine.model() + ":"
                + Objects.hash(engine.vendor().apiKey(), engine.vendor().baseUrl());
    }
}
