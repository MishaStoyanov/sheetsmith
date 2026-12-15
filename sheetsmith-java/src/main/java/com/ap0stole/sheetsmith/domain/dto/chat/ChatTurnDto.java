package com.ap0stole.sheetsmith.domain.dto.chat;

import com.ap0stole.sheetsmith.domain.dto.PlanResponseDto;

/**
 * Result of one chat turn.
 *
 * @param message  the answer, with the chain of steps that produced it
 * @param mutated  whether the sheet changed. The grid re-fetches the working copy when it did,
 *                 and leaves it alone when the turn only answered a question
 * @param revision the revision after the turn — the same number if nothing was written
 * @param plan     the edits the turn proposes, to be reviewed and applied in the improve flow;
 *                 null when it only answered. Nothing is changed by the chat itself
 */
public record ChatTurnDto(
        ChatMessageDto message,
        boolean mutated,
        int revision,
        PlanResponseDto plan
) {
}
