package com.ap0stole.sheetsmith.domain.dto.chat;

import com.ap0stole.sheetsmith.domain.entity.ChatMessage;

import java.time.LocalDateTime;
import java.util.List;

/**
 * One message of the conversation.
 *
 * @param proposed how many edits the answer proposes. They are fetched as a plan to review with
 *                 /messages/{id}/plan; nothing has been changed
 */
public record ChatMessageDto(
        Long id,
        String role,
        String content,
        List<ChatStepDto> steps,
        Integer revisionAfter,
        LocalDateTime createdAt,
        int proposed
) {

    public static ChatMessageDto from(ChatMessage message, List<ChatStepDto> steps) {
        return new ChatMessageDto(
                message.getId(),
                message.getRole().name(),
                message.getContent(),
                steps,
                message.getRevisionAfter(),
                message.getCreatedAt(),
                // Answers from when the chat edited the sheet itself carry a revision: those are done.
                message.getRevisionAfter() == null ? ChatStepDto.proposed(steps).size() : 0);
    }
}
