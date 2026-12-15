package com.ap0stole.sheetsmith.services.chat;

import com.ap0stole.sheetsmith.domain.dto.PlanResponseDto;
import com.ap0stole.sheetsmith.domain.dto.PlanStepDto;
import com.ap0stole.sheetsmith.domain.dto.chat.ChatMessageDto;
import com.ap0stole.sheetsmith.domain.dto.chat.ChatStepDto;
import com.ap0stole.sheetsmith.domain.entity.ChatMessage;
import com.ap0stole.sheetsmith.domain.entity.DocumentSession;
import com.ap0stole.sheetsmith.domain.enums.ChatRole;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.services.DocumentSessionService;
import com.ap0stole.sheetsmith.services.JobService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChatPlanServiceTest {

    private final DocumentSession session = DocumentSession.create("a.xlsx", "");
    private final DocumentSessionService sessions = mock(DocumentSessionService.class);
    private final JobService jobs = mock(JobService.class);
    private final ChatPlanService service = new ChatPlanService(sessions, jobs, new ObjectMapper());

    @Test
    @DisplayName("a saved answer gives its plan back: the edits that worked, once each, under its own question")
    void rebuiltFromSavedSteps() {
        String freeze = "{\"rows\":1}";
        when(sessions.require("s")).thenReturn(session);
        when(sessions.history("s")).thenReturn(List.of(
                message(1, ChatRole.USER, "freeze the header", null),
                message(2, ChatRole.ASSISTANT, "ok", null,
                        step("READ_RANGE", "{}", true, false), step("SORT_DATA", "{}", false, true),
                        step("FREEZE_PANES", freeze, true, true), step("FREEZE_PANES", freeze, true, true)),
                message(3, ChatRole.USER, "thanks", null)));
        PlanResponseDto plan = new PlanResponseDto("t", List.of());
        when(jobs.planFromSteps(any(), any(), any())).thenReturn(plan);

        assertThat(service.plan("s", 2)).isSameAs(plan);

        ArgumentCaptor<List<PlanStepDto>> steps = ArgumentCaptor.captor();
        verify(jobs).planFromSteps(eq(session), eq("Chat: freeze the header"), steps.capture());
        assertThat(steps.getValue()).containsExactly(new PlanStepDto(0, "FREEZE_PANES", Map.of("rows", 1), null));
    }

    @Test
    @DisplayName("an answer without edits, an unknown one and an edit already made have no plan")
    void nothingToReview() {
        when(sessions.history("s")).thenReturn(List.of(
                message(1, ChatRole.ASSISTANT, "42", null, step("READ_RANGE", "{}", true, false)),
                message(2, ChatRole.ASSISTANT, "done", 4, step("SORT_DATA", "{}", true, true))));

        for (long id : new long[]{1, 2, 99}) {
            assertThatThrownBy(() -> service.plan("s", id)).isInstanceOf(ApiException.class);
        }
    }

    private ChatMessageDto message(long id, ChatRole role, String text, Integer revision, ChatStepDto... steps) {
        ChatMessage message = ChatMessage.of(session, role, text);
        message.setId(id);
        message.setRevisionAfter(revision);
        return ChatMessageDto.from(message, List.of(steps));
    }

    private static ChatStepDto step(String tool, String args, boolean success, boolean mutating) {
        return new ChatStepDto(0, tool, "", "", args, success, null, mutating);
    }
}
