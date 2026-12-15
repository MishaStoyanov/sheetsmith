package com.ap0stole.sheetsmith.services.chat;

import com.ap0stole.sheetsmith.configs.ConditionalOnChatEnabled;
import com.ap0stole.sheetsmith.domain.dto.PlanResponseDto;
import com.ap0stole.sheetsmith.domain.dto.PlanStepDto;
import com.ap0stole.sheetsmith.domain.dto.chat.ChatMessageDto;
import com.ap0stole.sheetsmith.domain.dto.chat.ChatStepDto;
import com.ap0stole.sheetsmith.domain.enums.ChatRole;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.services.DocumentSessionService;
import com.ap0stole.sheetsmith.services.JobService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns an answer's proposed edits into a plan to review. Worked out from the saved steps each time
 * it is asked for, so a proposal outlives a page reload, a restart and an earlier review of it.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnChatEnabled
public class ChatPlanService {

    private final DocumentSessionService sessions;
    private final JobService jobs;
    private final ObjectMapper mapper;

    public PlanResponseDto plan(String sessionId, long messageId) {
        String question = "";
        for (ChatMessageDto message : sessions.history(sessionId)) {
            if (ChatRole.USER.name().equals(message.role())) {
                question = message.content();
            }
            if (message.id() == messageId && message.proposed() > 0) {
                return jobs.planFromSteps(sessions.require(sessionId), "Chat: " + question,
                        planSteps(message.steps(), mapper));
            }
        }
        throw new ApiException(ErrorCode.VALIDATION_ERROR, "That answer proposes no changes", "messageId");
    }

    static List<PlanStepDto> planSteps(List<ChatStepDto> steps, ObjectMapper mapper) {
        List<PlanStepDto> plan = new ArrayList<>();
        for (ChatStepDto step : ChatStepDto.proposed(steps)) {
            plan.add(new PlanStepDto(plan.size(), step.tool(),
                    mapper.readValue(step.args(), new TypeReference<>() {
                    }), null));
        }
        return plan;
    }
}
