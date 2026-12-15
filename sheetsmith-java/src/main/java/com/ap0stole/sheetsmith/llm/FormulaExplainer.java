package com.ap0stole.sheetsmith.llm;

import com.ap0stole.sheetsmith.domain.dto.LlmSettingsDto;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.services.LlmSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Says in words what one formula does. It is given the formula and the titles of what it reads, no values. */
@Slf4j
@Service
@RequiredArgsConstructor
public class FormulaExplainer {

    private static final String SYSTEM = """
            You explain Excel formulas to somebody who does not write them.
            Say what the result means first, then how it is worked out, in at most four short sentences.
            Use the column titles instead of cell addresses wherever you are given them.
            You see the formula only, not the data: never state or guess a value.
            Reply with one JSON object: {"explanation": "..."}
            """;

    private final LlmSettingsService settingsService;
    private final LlmClientFactory clients;
    private final ObjectMapper mapper;

    public record Answer(String text, TokenUsage usage, LlmEngine engine) {
    }

    public Answer explain(String formula, String context) {
        LlmSettingsDto settings = settingsService.active();
        try {
            ChatResponse response = ChatClient.builder(clients.getChatModel(settings, SettingsLlmConfigSource.CHAT))
                    .defaultSystem(SYSTEM).build()
                    .prompt().user("Formula: " + formula + "\n" + context).call().chatResponse();
            String raw = response == null || response.getResult() == null ? "" : response.getResult().getOutput().getText();
            return new Answer(read(raw == null ? "" : raw), TokenUsage.from(response), LlmEngine.of(settings));
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("Explaining a formula failed", e);
            throw new ApiException(ErrorCode.LLM_FAILURE, LlmFailures.humanize(e));
        }
    }

    private String read(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start >= 0 && end > start) {
            JsonNode explanation = mapper.readTree(raw.substring(start, end + 1)).path("explanation");
            if (explanation.isString() && !explanation.asString().isBlank()) {
                return explanation.asString().strip();
            }
        }
        throw new ApiException(ErrorCode.LLM_FAILURE, "The AI did not give a usable explanation — try again");
    }
}
